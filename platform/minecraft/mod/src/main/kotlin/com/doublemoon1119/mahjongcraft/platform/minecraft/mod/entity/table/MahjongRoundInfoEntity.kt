package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.AnimatedMahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.HiddenDebugHitboxEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedMatchNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableOverlayVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 桌面中央局況顯示用的純視覺 entity——只同步組成畫面內容需要的原始數值（[lines]，實際顯示什麼完全由
 * 規則模組決定），不同步已經翻譯好的文字——翻譯必須在 client 端依各自語系解析，不能在 server 端就
 * 烘焙成固定語言的字串，見 `EntityMahjongRoundInfoPresenter`／`MahjongRoundInfoEntityRenderer` 的
 * 分工：server 只決定「數值」，client renderer 才決定「怎麼翻譯成文字」。
 *
 * 每張桌子固定只有一個，不像牌／點棒有多個 UUID 各自代表獨立的牌局物件，因此不需要
 * `managedByGame`／`managedTableId` 以外的識別欄位——找既有 entity 時直接依 [managedTableId] 搜尋
 * 即可，見 `EntityMahjongRoundInfoPresenter`。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongRoundInfoEntity(
    type: EntityType<out MahjongRoundInfoEntity>,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    HiddenDebugHitboxEntity,
    RecheckedManagedEntity {
    /**
     * 要顯示的完整內容，依序顯示——`SynchedEntityData` 只能同步基本型別，這裡編碼成 JSON 存進一個
     * `EntityDataAccessor<String>`，client 端 renderer 解碼後才依認得的 key 翻譯成文字，見
     * [MahjongRoundInfoEntity] KDoc 同一套分工。各行語意由規則模組決定。
     */
    var lines: List<RoundInfoLine>
        get() = RoundInfoLineCodec.decode(entityData[LINES])
        set(value) = entityData.set(LINES, RoundInfoLineCodec.encode(value))

    /** 牌牆中最多會翻開幾張牌，包含已經翻開的。滑鼠模式以牌背補上還沒翻開的張數。規則不翻牌時為 0。 */
    var maximumFaceUpWallTiles: Int
        get() = entityData[MAXIMUM_FACE_UP_WALL_TILES]
        set(value) = entityData.set(MAXIMUM_FACE_UP_WALL_TILES, value)

    /**
     * 所屬對局是否因所有真人都離線而暫停。client 端 renderer 依此在面板最後加上一行暫停提示。
     *
     * - 伺服器每個 tick 依 [OfflineMatchPause.isPaused] 更新，值沒變時不會重新同步。
     * - 不寫進存檔。區塊載入或伺服器重新啟動後，由下一個 tick 依目前的暫停狀態重新決定。
     */
    var offlinePaused: Boolean
        get() = entityData[OFFLINE_PAUSED]
        private set(value) = entityData.set(OFFLINE_PAUSED, value)

    /** 正式牌局所屬麻將桌。未指派時為 `null`。 */
    override var managedTableId: Uuid?
        get() = entityData[MANAGED_TABLE_ID]
            .takeIf(String::isNotBlank)
            ?.let { encoded -> parseCanonicalUuidOrNull(encoded) }
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 所屬場次。尚未指派或資料損壞時為 `null`，此時視為擁有者不在。只在伺服器端使用。 */
    var managedMatchId: Uuid? = null
        private set

    init {
        setNoGravity(true)
    }

    /** 目前局況顯示隱形 lease 的絕對截止時間。沒有 lease 時為 [Long.MIN_VALUE]。 */
    private var hiddenUntilGameTime: Long = Long.MIN_VALUE

    /** 以所屬場次判斷擁有者，見 [ManagedEntityOwnership]。 */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership = ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)

    /** 伺服器端每個 tick 套用隱藏期限與離線暫停狀態。擁有者已不在場地時由 [managedOwnership] 先移除。 */
    override fun tick() {
        super.tick()
        if (level().isClientSide || isRemoved) return
        applyVisibility()
        val pause = GlobalContext.get().get<OfflineMatchPauseLookup>().find(level() as ServerLevel)
        offlinePaused = managedTableId?.let { pause?.isPaused(it) } == true
    }

    /** 純視覺物件，不提供物理阻擋、不參與推擠、不能被互動選取。 */
    override fun canBeCollidedWith(): Boolean = false

    override fun isPushable(): Boolean = false

    override fun isPickable(): Boolean = false

    /** 覆蓋 billboard 的實際顯示範圍，避免攝影機只依 entity 錨點附近的小範圍進行視錐裁切。 */
    override fun getBoundingBoxForCulling(): AABB = AABB(
        x - WIDTH / 2.0,
        y - HEIGHT / 2.0,
        z - WIDTH / 2.0,
        x + WIDTH / 2.0,
        y + HEIGHT / 2.0,
        z + WIDTH / 2.0,
    )

    /**
     * 將 entity 標記為指定正式牌局桌子與場次管理。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid) {
        check(!level().isClientSide) { "Managed round info display must be assigned by the server" }
        managedTableId = tableId
        managedMatchId = matchId
    }

    /**
     * 隱形到 [gameTime]。重複呼叫只能延長期限，期限隨 entity 保存。
     *
     * @param gameTime 隱形 lease 結束的 server game time。
     */
    fun hideUntil(gameTime: Long) {
        check(!level().isClientSide) { "Round info visibility lease must be changed by the server" }
        val extendedUntil = TableOverlayVisibility.extend(hiddenUntilGameTime, gameTime)
        if (extendedUntil == hiddenUntilGameTime) return
        hiddenUntilGameTime = extendedUntil
        applyVisibility()
    }

    /**
     * 保持隱形直到管理此顯示的牌局清除 entity。
     *
     * 終局面板結束後會立即返回房間，不應先恢復局況顯示再清除。隱藏期限會保存，載入與每次更新時都依期限恢復顯示狀態。
     */
    fun hideUntilRemoved() {
        check(!level().isClientSide) { "Round info visibility lease must be changed by the server" }
        hiddenUntilGameTime = Long.MAX_VALUE
        applyVisibility()
    }

    /** 新局已確定開始時解除所有舊 presentation lease，立即恢復局況顯示。 */
    fun showNow() {
        check(!level().isClientSide) { "Round info visibility lease must be changed by the server" }
        hiddenUntilGameTime = Long.MIN_VALUE
        applyVisibility()
    }

    /**
     * 局況顯示沒有專屬瞬間動畫。
     *
     * @param step 不支援的自訂動畫步驟（型別本身為 `Nothing`）。
     */
    override fun applyCustomStep(step: Nothing) = error("Round info display has no custom animation step")

    /**
     * 局況顯示不支援位移動畫。
     *
     * @param step 不支援的位移動畫步驟。
     * @param startGameTime 位移動畫原定的絕對開始時間。此 entity 不接受該步驟。
     */
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) = error("Round info display does not support motion animation")

    /**
     * 局況顯示沒有可序列化的專屬動畫。
     *
     * @param step 不支援的自訂動畫步驟（型別本身為 `Nothing`）。
     * @param nbt 動畫步驟原定寫入的 NBT。此 entity 不接受該步驟。
     */
    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = error("Round info display has no custom animation step")

    /**
     * 局況顯示沒有可還原的專屬動畫。
     *
     * @param nbt 動畫步驟原定讀取的 NBT。此 entity 不接受自訂動畫步驟。
     */
    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("Round info display has no custom animation step")

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(LINES, "")
        data.define(MANAGED_TABLE_ID, "")
        data.define(OFFLINE_PAUSED, false)
        data.define(MAXIMUM_FACE_UP_WALL_TILES, 0)
    }

    /**
     * 從 NBT 還原同步內容、桌子識別及隱形 lease。
     *
     * @param nbt entity 的持久化資料。
     */
    override fun readSavedData(nbt: CompoundTag) {
        entityData.set(LINES, nbt.readString(NBT_KEY_LINES))
        maximumFaceUpWallTiles = nbt.readInt(NBT_KEY_MAXIMUM_FACE_UP_WALL_TILES)
        managedTableId = ManagedTableNbt.read(nbt)
        managedMatchId = ManagedMatchNbt.read(nbt)
        hiddenUntilGameTime = TableOverlayVisibilityNbt.read(nbt)
        readAnimationQueueFromNbt(nbt)
        applyVisibility()
    }

    /**
     * 將同步內容、桌子識別及隱形 lease 寫入 NBT。
     *
     * @param nbt 接收 entity 持久化資料的 NBT。
     */
    override fun writeSavedData(nbt: CompoundTag) {
        nbt.putString(NBT_KEY_LINES, entityData[LINES])
        nbt.putInt(NBT_KEY_MAXIMUM_FACE_UP_WALL_TILES, maximumFaceUpWallTiles)
        ManagedTableNbt.write(nbt, managedTableId)
        ManagedMatchNbt.write(nbt, managedMatchId)
        TableOverlayVisibilityNbt.write(nbt, hiddenUntilGameTime)
        writeAnimationQueueToNbt(nbt)
    }

    /** 依已保存的期限設定伺服器隱藏狀態。每個伺服器 tick 與期限變更時套用，是隱藏狀態的唯一來源。 */
    private fun applyVisibility() {
        if (!level().isClientSide) isInvisible = TableOverlayVisibility.isHidden(hiddenUntilGameTime, level().gameTime)
    }

    companion object {
        /** 足以涵蓋目前三行本地化文字面板的水平 debug／追蹤寬度。 */
        const val WIDTH: Float = 3.0f

        /** 足以涵蓋目前三行本地化文字面板的垂直 debug／追蹤高度。 */
        const val HEIGHT: Float = 1.5f

        /** 局況顯示行內容的世界存檔 key。 */
        private const val NBT_KEY_LINES = "Lines"

        /** 牌牆中最多會翻開幾張牌的世界存檔 key。 */
        private const val NBT_KEY_MAXIMUM_FACE_UP_WALL_TILES = "MaximumFaceUpWallTiles"

        /** 同步要顯示的完整內容，編碼格式見 [lines]。 */
        private val LINES: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongRoundInfoEntity::class.java, EntityDataSerializers.STRING)

        /** 同步離線暫停狀態，見 [offlinePaused]。 */
        private val OFFLINE_PAUSED: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(MahjongRoundInfoEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步牌牆中最多會翻開幾張牌，見 [maximumFaceUpWallTiles]。 */
        private val MAXIMUM_FACE_UP_WALL_TILES: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(MahjongRoundInfoEntity::class.java, EntityDataSerializers.INT)

        /** 同步所屬麻將桌 UUID。空字串表示尚未指派。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(MahjongRoundInfoEntity::class.java, EntityDataSerializers.STRING)
    }
}
