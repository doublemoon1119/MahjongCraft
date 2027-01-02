package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedMatchNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.DistinctFailureGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableOverlayVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerScoreChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.mahjongTableFacingFromNameOrDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import kotlin.uuid.Uuid

/**
 * 一桌一個、同步完整公開玩家快照的純視覺 entity。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongPlayerInfoEntity(
    type: EntityType<out MahjongPlayerInfoEntity>,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    HiddenDebugHitboxEntity,
    RecheckedManagedEntity {
    /** 同一份解不出來的玩家資料只記錄一次警告。 */
    private val unreadablePlayers = DistinctFailureGate<String>()

    /** 同步的玩家快照。資料解不出來時視為沒有玩家，並對同一份資料記錄一次警告（不含資料內容）。 */
    var players: List<MahjongPlayerInfoEntry>
        get() {
            val raw = entityData[PLAYERS]
            val entries = try {
                JSON.decodeFromString<List<PlayerEntryDto>>(raw)
            } catch (error: Exception) {
                if (unreadablePlayers.shouldReport(raw)) {
                    logger.warn("Player info entity {} has unreadable player data; showing no players", uuid, error)
                }
                return emptyList()
            }
            unreadablePlayers.clear()
            return entries.mapNotNull(PlayerEntryDto::toDomain)
        }
        set(value) = entityData.set(PLAYERS, JSON.encodeToString(value.map(PlayerEntryDto::fromDomain)))

    /** 短暫顯示中的分數增減。只供呈現，不寫入存檔，資料解不出來時視為沒有。 */
    var scoreChanges: List<MahjongPlayerScoreChange>
        get() = runCatching { JSON.decodeFromString<List<ScoreChangeDto>>(entityData[SCORE_CHANGES]) }
            .getOrDefault(emptyList())
            .mapNotNull(ScoreChangeDto::toDomain)
        set(value) = entityData.set(SCORE_CHANGES, JSON.encodeToString(value.map(ScoreChangeDto::fromDomain)))

    /** 莊家玩家 UUID。資料未設定或損壞時為 `null`。 */
    var dealerPlayerId: Uuid?
        get() = entityData[DEALER_PLAYER_ID].takeIf(String::isNotBlank)?.let { parseCanonicalUuidOrNull(it) }
        set(value) = entityData.set(DEALER_PLAYER_ID, value?.toString().orEmpty())

    /** 觀看此桌時的座位方向。未知值使用北向預設。 */
    var tableFacing: MahjongTableFacing
        get() = mahjongTableFacingFromNameOrDefault(entityData[TABLE_FACING])
        set(value) = entityData.set(TABLE_FACING, value.name)

    /** 所屬麻將桌。尚未指派或資料損壞時為 `null`。 */
    override var managedTableId: Uuid?
        get() = entityData[MANAGED_TABLE_ID].takeIf(String::isNotBlank)?.let { parseCanonicalUuidOrNull(it) }
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 所屬場次。尚未指派或資料損壞時為 `null`，此時視為擁有者不在。只在伺服器端使用。 */
    var managedMatchId: Uuid? = null
        private set

    /** 所屬桌子的控制方塊位置，用來定期檢查此資訊 entity 是否仍有效。 */
    private var controllerPos: BlockPos? = null

    /** 目前隱藏租約的絕對結束時間。`Long.MIN_VALUE` 表示沒有隱藏租約。 */
    private var hiddenUntilGameTime: Long = Long.MIN_VALUE

    init {
        setNoGravity(true)
    }

    /**
     * 指派所屬桌子、場次與用來檢查桌子是否仍有效的控制方塊位置。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     * @param controllerPos 該桌控制方塊位置。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid, controllerPos: BlockPos) {
        check(!level().isClientSide) { "Managed player info must be assigned by the server" }
        managedTableId = tableId
        managedMatchId = matchId
        this.controllerPos = controllerPos.immutable()
    }

    /**
     * 將玩家公開資訊隱藏至指定絕對遊戲時間。
     *
     * @param gameTime 隱藏租約結束的 server game time。不晚於現有期限時不改變期限。
     */
    fun hideUntil(gameTime: Long) {
        check(!level().isClientSide) { "Player info visibility lease must be changed by the server" }
        val extendedUntil = TableOverlayVisibility.extend(hiddenUntilGameTime, gameTime)
        if (extendedUntil == hiddenUntilGameTime) return
        hiddenUntilGameTime = extendedUntil
        applyVisibility()
    }

    /** 將玩家公開資訊隱藏至此 entity 被移除。 */
    fun hideUntilRemoved() {
        check(!level().isClientSide) { "Player info visibility lease must be changed by the server" }
        hiddenUntilGameTime = Long.MAX_VALUE
        applyVisibility()
    }

    /** 新局已確定開始時解除所有舊 presentation lease，立即恢復玩家公開資訊。 */
    fun showNow() {
        check(!level().isClientSide) { "Player info visibility lease must be changed by the server" }
        hiddenUntilGameTime = Long.MIN_VALUE
        applyVisibility()
    }

    /** 以所屬場次判斷擁有者，見 [ManagedEntityOwnership]。 */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership = ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)

    /**
     * 伺服器端每個 tick 套用隱藏期限，定期確認所屬桌子還在。擁有者已不在場地時由 [managedOwnership] 先移除。
     */
    override fun tick() {
        super.tick()
        if (level().isClientSide || isRemoved) return
        applyVisibility()
        if (tickCount % ORPHAN_CHECK_INTERVAL_TICKS != 0) return
        val expectedId = managedTableId ?: return discard()
        val pos = controllerPos ?: return discard()
        if (MahjongTableLookup.find(level(), pos, expectedId) == null) discard()
    }

    override fun canBeCollidedWith(): Boolean = false
    override fun isPushable(): Boolean = false
    override fun isPickable(): Boolean = false
    override fun applyCustomStep(step: Nothing) = error("Player info has no custom animation step")
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) = error("Player info does not support motion")
    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = error("Player info has no custom animation step")
    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("Player info has no custom animation step")

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(PLAYERS, "[]")
        data.define(DEALER_PLAYER_ID, "")
        data.define(TABLE_FACING, MahjongTableFacing.NORTH.name)
        data.define(MANAGED_TABLE_ID, "")
        data.define(SCORE_CHANGES, "[]")
    }

    override fun readSavedData(nbt: CompoundTag) {
        entityData.set(PLAYERS, nbt.readString(NBT_PLAYERS).ifBlank { "[]" })
        dealerPlayerId = nbt.readString(NBT_DEALER).takeIf(String::isNotBlank)?.let { parseCanonicalUuid(it) }
        entityData.set(TABLE_FACING, mahjongTableFacingFromNameOrDefault(nbt.readString(NBT_FACING)).name)
        managedTableId = ManagedTableNbt.read(nbt)
        managedMatchId = ManagedMatchNbt.read(nbt)
        if (nbt.contains(NBT_CONTROLLER_X)) {
            controllerPos = BlockPos(nbt.readInt(NBT_CONTROLLER_X), nbt.readInt(NBT_CONTROLLER_Y), nbt.readInt(NBT_CONTROLLER_Z))
        }
        hiddenUntilGameTime = TableOverlayVisibilityNbt.read(nbt)
        readAnimationQueueFromNbt(nbt)
        applyVisibility()
    }

    override fun writeSavedData(nbt: CompoundTag) {
        nbt.putString(NBT_PLAYERS, entityData[PLAYERS])
        dealerPlayerId?.let { nbt.putString(NBT_DEALER, it.toString()) }
        nbt.putString(NBT_FACING, entityData[TABLE_FACING])
        ManagedTableNbt.write(nbt, managedTableId)
        ManagedMatchNbt.write(nbt, managedMatchId)
        controllerPos?.let {
            nbt.putInt(NBT_CONTROLLER_X, it.x)
            nbt.putInt(NBT_CONTROLLER_Y, it.y)
            nbt.putInt(NBT_CONTROLLER_Z, it.z)
        }
        TableOverlayVisibilityNbt.write(nbt, hiddenUntilGameTime)
        writeAnimationQueueToNbt(nbt)
    }

    /** 依已保存的期限設定伺服器隱藏狀態。每個伺服器 tick 與期限變更時套用，是隱藏狀態的唯一來源。 */
    private fun applyVisibility() {
        if (!level().isClientSide) isInvisible = TableOverlayVisibility.isHidden(hiddenUntilGameTime, level().gameTime)
    }

    companion object {
        const val WIDTH = 8f
        const val HEIGHT = 6f
        private const val ORPHAN_CHECK_INTERVAL_TICKS = 100
        private const val NBT_PLAYERS = "Players"
        private const val NBT_DEALER = "DealerPlayerId"
        private const val NBT_FACING = "TableFacing"
        private const val NBT_CONTROLLER_X = "ControllerX"
        private const val NBT_CONTROLLER_Y = "ControllerY"
        private const val NBT_CONTROLLER_Z = "ControllerZ"

        private val JSON = Json
        private val logger = mahjongCraftLogger(MahjongPlayerInfoEntity::class)
        private val PLAYERS: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongPlayerInfoEntity::class.java, EntityDataSerializers.STRING)
        private val DEALER_PLAYER_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongPlayerInfoEntity::class.java, EntityDataSerializers.STRING)
        private val TABLE_FACING: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongPlayerInfoEntity::class.java, EntityDataSerializers.STRING)
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongPlayerInfoEntity::class.java, EntityDataSerializers.STRING)
        private val SCORE_CHANGES: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongPlayerInfoEntity::class.java, EntityDataSerializers.STRING)
    }
}

/**
 * 供 tracked data 序列化短暫分數增減的內部 DTO。
 *
 * @property seatIndex 增減的玩家座位。
 * @property delta 點數增減。
 * @property startGameTime 開始顯示的遊戲時間。
 * @property endGameTime 停止顯示的遊戲時間。
 * @property reasonId 收付原因的識別碼。
 */
@Serializable
internal data class ScoreChangeDto(
    val seatIndex: Int,
    val delta: Int,
    val startGameTime: Long,
    val endGameTime: Long,
    val reasonId: String,
) {
    /**
     * 還原領域資料。數值不合法時略過該筆。
     *
     * @return 有效的分數增減。資料無效時為 `null`。
     */
    fun toDomain(): MahjongPlayerScoreChange? = runCatching { MahjongPlayerScoreChange(seatIndex, delta, startGameTime, endGameTime, reasonId) }.getOrNull()

    companion object {
        /**
         * 將領域資料轉換為可同步的 DTO。
         *
         * @param value 要轉換的分數增減。
         * @return 可序列化的分數增減。
         */
        fun fromDomain(value: MahjongPlayerScoreChange) = ScoreChangeDto(value.seatIndex, value.delta, value.startGameTime, value.endGameTime, value.reasonId)
    }
}

/**
 * 供 tracked data 序列化玩家公開快照的內部 DTO。
 *
 * @property playerId 玩家 UUID 的文字形式。
 * @property playerName 玩家顯示名稱。沒有名稱時為 `null`。
 * @property isAi 玩家是否由 AI 操控。
 * @property seatIndex 玩家座位索引。
 * @property seatWind 座位風的名稱。
 * @property score 玩家目前分數。
 * @property indicators 玩家公開指示器。
 */
@Serializable
internal data class PlayerEntryDto(
    val playerId: String,
    val playerName: String?,
    val isAi: Boolean,
    val seatIndex: Int,
    val seatWind: String,
    val score: Int,
    val indicators: List<IndicatorDto>,
) {
    /**
     * 將此序列化條目還原為領域資料。未知座位風位或 UUID 無效時略過該筆，避免錯誤資料被當成其他玩家。
     *
     * @return 有效的玩家公開資料。資料無效時為 `null`。
     */
    fun toDomain(): MahjongPlayerInfoEntry? {
        val wind = Wind.entries.firstOrNull { it.name == seatWind } ?: return null
        val id = parseCanonicalUuidOrNull(playerId) ?: return null
        return runCatching {
            MahjongPlayerInfoEntry(
                playerId = id,
                playerName = playerName,
                isAi = isAi,
                seatIndex = seatIndex,
                seatWind = wind,
                score = score,
                indicators = indicators.map(IndicatorDto::toDomain),
            )
        }.getOrNull()
    }

    companion object {
        /**
         * 將領域玩家公開資料轉換為可同步的 DTO。
         *
         * @param value 要轉換的玩家公開資料。
         * @return 可序列化的玩家條目。
         */
        fun fromDomain(value: MahjongPlayerInfoEntry) = PlayerEntryDto(
            playerId = value.playerId.toString(),
            playerName = value.playerName,
            isAi = value.isAi,
            seatIndex = value.seatIndex,
            seatWind = value.seatWind.name,
            score = value.score,
            indicators = value.indicators.map(IndicatorDto::fromDomain),
        )
    }
}

/**
 * 以穩定文字欄位編碼公開玩家指示器。
 *
 * @property id 指示器識別碼。
 * @property kind 指示器種類標記。
 * @property value 數值或選項內容。marker 類型不帶值。
 */
@Serializable
internal data class IndicatorDto(val id: String, val kind: String, val value: String?) {
    /**
     * 還原領域指示器值。未知種類按無值 marker 處理，count／option 缺值則視為格式錯誤。
     *
     * @return 還原的公開玩家指示器。
     */
    fun toDomain() = PublicPlayerIndicator(
        id = id,
        indicatorValue = when (kind) {
            "count" -> PublicPlayerIndicatorValue.Count(checkNotNull(value).toInt())
            "option" -> PublicPlayerIndicatorValue.Option(checkNotNull(value))
            else -> PublicPlayerIndicatorValue.Marker
        },
    )

    companion object {
        /**
         * 將領域指示器編碼為穩定的種類與值欄位。
         *
         * @param indicator 要轉換的公開玩家指示器。
         * @return 可序列化的指示器 DTO。
         */
        fun fromDomain(indicator: PublicPlayerIndicator): IndicatorDto = when (val indicatorValue = indicator.indicatorValue) {
            PublicPlayerIndicatorValue.Marker -> IndicatorDto(indicator.id, "marker", null)
            is PublicPlayerIndicatorValue.Count -> IndicatorDto(indicator.id, "count", indicatorValue.value.toString())
            is PublicPlayerIndicatorValue.Option -> IndicatorDto(indicator.id, "option", indicatorValue.optionId)
        }
    }
}
