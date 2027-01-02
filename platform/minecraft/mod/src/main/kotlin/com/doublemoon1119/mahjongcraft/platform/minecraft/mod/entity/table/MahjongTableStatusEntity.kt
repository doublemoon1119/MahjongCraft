package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.mahjongTableFacingFromNameOrDefault
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TurnMarkerFade
import kotlinx.serialization.json.Json
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 平放在桌面中央的局況面板。每張桌子固定一個，只在對局中存在。
 *
 * - 只同步數值，文字與外觀由用戶端的 renderer 決定。
 * - 各家資料與文字行由 [show] 更新。輪到誰（[turnSeat]）與桌子中央的物件（[centerEntityIds]）每個 tick 由
 *   [TableStatusSource] 重新決定，不寫入存檔。
 * - [page] 與 [turnFade] 只存在於用戶端，每位玩家各自切換頁面。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class MahjongTableStatusEntity(
    type: EntityType<out MahjongTableStatusEntity>,
    world: Level,
) : AnimatedMahjongEntity<Nothing>(type, world),
    HiddenDebugHitboxEntity,
    RecheckedManagedEntity {
    /** 依座位順序排列的各家資料。資料解不出來時視為沒有。 */
    val seats: List<TableStatusSeat>
        get() = decodedSeats.of(entityData[SEATS])

    /** 莊家的座位。 */
    val dealerSeat: Int
        get() = entityData[DEALER_SEAT]

    /** 規則提供的面板文字行。 */
    val lines: List<RoundInfoLine>
        get() = decodedLines.of(entityData[LINES])

    /** 麻將桌的水平朝向。 */
    val tableFacing: MahjongTableFacing
        get() = mahjongTableFacingFromNameOrDefault(entityData[TABLE_FACING])

    /** 目前要顯示提示的座位。沒有輪到特定一家時為 null。 */
    val turnSeat: Int?
        get() = entityData[TURN_SEAT].takeIf { it != NO_SEAT }

    /** 放在桌子中央、與文字輪流顯示的實體 UUID。 */
    val centerEntityIds: Set<Uuid>
        get() = decodedCenter.of(entityData[CENTER_ENTITIES])

    /** 解好的各家資料。 */
    private val decodedSeats = DecodedText { text -> runCatching { Json.decodeFromString<List<TableStatusSeat>>(text) }.getOrDefault(emptyList()) }

    /** 解好的文字行。 */
    private val decodedLines = DecodedText(RoundInfoLineCodec::decode)

    /** 解好的中央實體 UUID。 */
    private val decodedCenter = DecodedText<Set<Uuid>> { text -> text.split(',').mapNotNullTo(mutableSetOf(), ::parseCanonicalUuidOrNull) }

    /** 用戶端目前的頁面，見 [TableStatusPages.pageAt]。 */
    var page: Int = 0

    /** 用戶端各家提示的淡入淡出進度。 */
    val turnFade: TurnMarkerFade = TurnMarkerFade()

    /** 正式牌局所屬麻將桌。未指派時為 null。 */
    override var managedTableId: Uuid?
        get() = parseCanonicalUuidOrNull(entityData[MANAGED_TABLE_ID])
        private set(value) = entityData.set(MANAGED_TABLE_ID, value?.toString().orEmpty())

    /** 所屬場次。尚未指派或資料損壞時為 null，此時視為擁有者不在。只在伺服器端使用。 */
    var managedMatchId: Uuid? = null
        private set

    /** 最近一次呈現的內容中輪到的座位。只在伺服器端使用，不寫入存檔。 */
    private var presentedTurnSeat: Int? = null

    /** 看過的中央物件識別。null 表示還沒有讀過，這時已在桌上的物件不算新出現。只在伺服器端使用。 */
    private var knownCenterKeys: Set<String>? = null

    /** 用戶端最近看到的 [CENTER_ARRIVALS]。 */
    private var seenArrivals: Int = 0

    init {
        setNoGravity(true)
    }

    /**
     * 指派所屬的桌子與場次。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param matchId 所屬場次 UUID。
     */
    fun assignToTable(tableId: Uuid, matchId: Uuid) {
        check(!level().isClientSide) { "Managed table status must be assigned by the server" }
        managedTableId = tableId
        managedMatchId = matchId
    }

    /**
     * 更新面板內容。
     *
     * @param content 面板的完整內容。
     * @param facing 麻將桌的水平朝向。
     */
    fun show(content: TableStatusContent, facing: MahjongTableFacing) {
        check(!level().isClientSide) { "Table status must be updated by the server" }
        entityData.set(SEATS, Json.encodeToString(content.seats))
        entityData.set(DEALER_SEAT, content.dealerSeat)
        entityData.set(LINES, RoundInfoLineCodec.encode(content.lines))
        entityData.set(TABLE_FACING, facing.name)
        presentedTurnSeat = content.activeSeat
    }

    /** 以所屬場次判斷擁有者，見 [ManagedEntityOwnership]。 */
    override fun managedOwnership(level: ServerLevel): ManagedOwnership = ManagedEntityOwnership.ofMatch(level, managedTableId, managedMatchId)

    /** 伺服器端更新輪到誰與中央物件；用戶端推進淡入淡出，中央出現新物件時回到物件頁。擁有者已不在場地時由 [managedOwnership] 先移除。 */
    override fun tick() {
        super.tick()
        if (isRemoved) return
        if (level().isClientSide) tickClient() else tickServer(level() as ServerLevel)
    }

    /**
     * 讀取即時資料。
     *
     * @param level 所在的伺服器世界。
     */
    private fun tickServer(level: ServerLevel) {
        val tableId = managedTableId ?: return
        val matchId = managedMatchId ?: return
        val source = GlobalContext.get().get<TableStatusSourceLookup>().find(level) ?: return
        entityData.set(TURN_SEAT, presentedTurnSeat?.takeIf { source.isTurnOf(tableId, matchId, it) } ?: NO_SEAT)
        // 新翻開的牌先隱形生成，等演出讓它出現時才算擺到桌子中央。
        val center = source.centerEntities(tableId, matchId).filterValues { level.getEntity(it.toJavaUuid())?.isInvisible == false }
        entityData.set(CENTER_ENTITIES, center.values.map(Uuid::toString).sorted().joinToString(","))
        val known = knownCenterKeys
        if (known != null && !known.containsAll(center.keys)) entityData.set(CENTER_ARRIVALS, entityData[CENTER_ARRIVALS] + 1)
        knownCenterKeys = center.keys
    }

    /** 推進用戶端的呈現狀態。 */
    private fun tickClient() {
        turnFade.tick(turnSeat)
        val arrivals = entityData[CENTER_ARRIVALS]
        if (arrivals != seenArrivals) {
            seenArrivals = arrivals
            page = 0
        }
    }

    override fun canBeCollidedWith(): Boolean = false
    override fun isPushable(): Boolean = false
    override fun isPickable(): Boolean = false
    override fun applyCustomStep(step: Nothing) = error("Table status has no custom animation step")
    override fun applyPlayMotion(step: AnimationStep.PlayMotion, startGameTime: Long) = error("Table status does not support motion animation")
    override fun serializeCustomStep(step: Nothing, nbt: CompoundTag) = error("Table status has no custom animation step")
    override fun deserializeCustomStep(nbt: CompoundTag): Nothing = error("Table status has no custom animation step")

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(SEATS, "[]")
        data.define(DEALER_SEAT, 0)
        data.define(LINES, "")
        data.define(TABLE_FACING, MahjongTableFacing.NORTH.name)
        data.define(TURN_SEAT, NO_SEAT)
        data.define(CENTER_ENTITIES, "")
        data.define(CENTER_ARRIVALS, 0)
        data.define(MANAGED_TABLE_ID, "")
    }

    override fun readSavedData(nbt: CompoundTag) {
        entityData.set(SEATS, nbt.readString(NBT_SEATS).ifBlank { "[]" })
        entityData.set(DEALER_SEAT, nbt.readInt(NBT_DEALER_SEAT))
        entityData.set(LINES, nbt.readString(NBT_LINES))
        entityData.set(TABLE_FACING, mahjongTableFacingFromNameOrDefault(nbt.readString(NBT_TABLE_FACING)).name)
        managedTableId = ManagedTableNbt.read(nbt)
        managedMatchId = ManagedMatchNbt.read(nbt)
        readAnimationQueueFromNbt(nbt)
    }

    override fun writeSavedData(nbt: CompoundTag) {
        nbt.putString(NBT_SEATS, entityData[SEATS])
        nbt.putInt(NBT_DEALER_SEAT, dealerSeat)
        nbt.putString(NBT_LINES, entityData[LINES])
        nbt.putString(NBT_TABLE_FACING, entityData[TABLE_FACING])
        ManagedTableNbt.write(nbt, managedTableId)
        ManagedMatchNbt.write(nbt, managedMatchId)
        writeAnimationQueueToNbt(nbt)
    }

    companion object {
        /** 涵蓋整個面板的寬度。 */
        const val WIDTH: Float = 0.6f

        /** 面板平放，只需要很小的高度。 */
        const val HEIGHT: Float = 0.1f

        /** 沒有輪到特定一家。 */
        private const val NO_SEAT: Int = -1

        private const val NBT_SEATS = "Seats"
        private const val NBT_DEALER_SEAT = "DealerSeat"
        private const val NBT_LINES = "Lines"
        private const val NBT_TABLE_FACING = "TableFacing"

        /** 同步各家資料，見 [seats]。 */
        private val SEATS: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.STRING)

        /** 同步莊家座位。 */
        private val DEALER_SEAT: EntityDataAccessor<Int> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.INT)

        /** 同步文字行，見 [lines]。 */
        private val LINES: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.STRING)

        /** 同步桌子朝向。 */
        private val TABLE_FACING: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.STRING)

        /** 同步輪到的座位，沒有時為 [NO_SEAT]。 */
        private val TURN_SEAT: EntityDataAccessor<Int> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.INT)

        /** 同步中央物件的實體 UUID，以逗號分隔。 */
        private val CENTER_ENTITIES: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.STRING)

        /** 同步中央出現新物件的次數。用戶端看到它改變就回到物件頁。 */
        private val CENTER_ARRIVALS: EntityDataAccessor<Int> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.INT)

        /** 同步所屬麻將桌 UUID。空字串表示尚未指派。 */
        private val MANAGED_TABLE_ID: EntityDataAccessor<String> = SynchedEntityData.defineId(MahjongTableStatusEntity::class.java, EntityDataSerializers.STRING)
    }
}

/**
 * 同步文字解出的內容。文字沒有改變時沿用上次的結果，每一幀讀取也不必重新解析。
 *
 * @param T 解出的型別。
 * @property decode 解析方式。
 */
private class DecodedText<T : Any>(private val decode: (String) -> T) {
    /** 上次解析的文字與結果。 */
    private var last: Pair<String, T>? = null

    /**
     * [text] 解出的內容。
     *
     * @param text 目前的文字。
     * @return 解出的內容。
     */
    fun of(text: String): T = last?.takeIf { it.first == text }?.second ?: decode(text).also { last = text to it }
}
