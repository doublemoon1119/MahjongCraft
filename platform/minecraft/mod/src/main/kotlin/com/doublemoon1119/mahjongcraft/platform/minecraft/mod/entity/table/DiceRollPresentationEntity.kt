package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimationSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DisplayVerdict
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedTableNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ServerConfirmedDisplayEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.SyncedDataDefiner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TableBusySourceEvents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 一次正式擲骰的聚合結果舞台。client 依絕對時間與最終點數繪製 3D 結果面板。
 *
 * - 屬於一次投擲（[ServerConfirmedDisplayEntity]），伺服器確認那次投擲仍有效才顯示，否則移除。
 *
 * @param type Minecraft entity 類型。
 * @param world 實體所屬世界。
 */
class DiceRollPresentationEntity(
    type: EntityType<out DiceRollPresentationEntity> = ModEntities.diceRollPresentation,
    world: Level,
) : MahjongEntity(type, world),
    RecheckedManagedEntity,
    ServerConfirmedDisplayEntity,
    TableBusySource {
    /** 所屬麻將桌。未完成設定或資料損壞時為 `null`。 */
    override val managedTableId: Uuid?
        get() = entityData[TABLE_ID].takeIf(String::isNotBlank)?.let { encoded -> parseCanonicalUuidOrNull(encoded) }

    /** 本次擲骰的最終點數，依投擲順序排列。 */
    val points: List<Int>
        get() = entityData[POINTS].split(",").mapNotNull(String::toIntOrNull).filter { it in VALID_POINT_RANGE }

    /** 最後一顆骰子停穩、結果面板開始揭示的絕對遊戲時間。 */
    val revealGameTime: Long
        get() = entityData[REVEAL_GAME_TIME]

    /** 結果面板與桌面骰子共同結束的絕對遊戲時間。 */
    val endGameTime: Long
        get() = entityData[END_GAME_TIME]

    /** 伺服器已確認所屬投擲仍有效。不寫入存檔，載入後為 false。 */
    val displayConfirmed: Boolean
        get() = entityData[DISPLAY_CONFIRMED]

    /** 所屬投擲（伺服器端）。未完成設定或資料損壞時為 null。 */
    private var rollKey: Uuid? = null

    init {
        setNoGravity(true)
    }

    /**
     * 生成前設定完整且不可變的擲骰結果時間線。
     *
     * @param tableId 所屬麻將桌 UUID。
     * @param rollKey 所屬投擲，呼叫者已在 [com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.dice.ActiveDiceRolls] 登記。
     * @param points 依投擲順序排列的骰子點數。
     * @param revealGameTime 最後一顆骰子停穩並開始揭示結果的絕對遊戲時間。
     * @param endGameTime 結果面板與桌面骰子共同結束的絕對遊戲時間。
     */
    fun configure(
        tableId: Uuid,
        rollKey: Uuid,
        points: List<Int>,
        revealGameTime: Long,
        endGameTime: Long,
    ) {
        check(!level().isClientSide) { "Dice roll presentation must be configured by the server" }
        require(points.size in SUPPORTED_DICE_COUNTS) { "Dice roll presentation must contain two or three dice" }
        require(points.all { it in VALID_POINT_RANGE }) { "Dice points must be between one and six" }
        require(endGameTime - revealGameTime == DiceRollAnimationSpec.EXTRA_VIEWING_TICKS.toLong()) {
            "Dice result duration must match the shared presentation duration"
        }
        this.rollKey = rollKey
        entityData.set(TABLE_ID, tableId.toString())
        entityData.set(POINTS, points.joinToString(","))
        entityData.set(REVEAL_GAME_TIME, revealGameTime)
        entityData.set(END_GAME_TIME, endGameTime)
        TableBusySourceEvents.refresh(this)
    }

    override val busyTableId: Uuid?
        get() = managedTableId

    /** 結果面板結束之前讓所屬牌桌整桌忙碌。 */
    override fun busyContributions(dimensionId: String): List<TableBusyContribution> = if (endGameTime > 0L) listOf(TableBusyContribution(TableBusyKind.WHOLE_TABLE, dimensionId, until = endGameTime)) else emptyList()

    /** 生成時由呈現者確認：呼叫者剛登記這次投擲。 */
    fun confirmDisplay() {
        check(!level().isClientSide) { "Dice roll presentation must be confirmed by the server" }
        entityData.set(DISPLAY_CONFIRMED, true)
    }

    override fun resetDisplayConfirmation() {
        entityData.set(DISPLAY_CONFIRMED, false)
    }

    /**
     * 取得含 partial tick 的結果階段相對時間。
     *
     * @param tickDelta 本 tick 的部分經過時間。
     */
    fun elapsedResultTicks(tickDelta: Float): Double = level().gameTime + tickDelta.toDouble() - revealGameTime

    /** 純視覺舞台不提供碰撞。 */
    override fun canBeCollidedWith(): Boolean = false

    /** 純視覺舞台不參與推擠。 */
    override fun isPushable(): Boolean = false

    /** 純視覺舞台不能被準星選取。 */
    override fun isPickable(): Boolean = false

    /** 覆蓋完整 billboard 範圍，避免只依小型 entity 錨點進行視錐裁切。 */
    override fun getBoundingBoxForCulling(): AABB = AABB(
        x - WIDTH / 2.0,
        y - HEIGHT / 2.0,
        z - WIDTH / 2.0,
        x + WIDTH / 2.0,
        y + HEIGHT / 2.0,
        z + WIDTH / 2.0,
    )

    /**
     * 伺服器每個 tick 先檢查舞台：
     * - 資料不合法：移除。
     * - 依 [DiceRollDisplay.verdict] 以 [endGameTime] 為截止時間確認所屬投擲：仍有效時確認，已無效或已到截止時間時移除，
     *   世界執行期間的服務無法取得時不確認、等之後的 tick。
     */
    override fun tick() {
        if (level().isClientSide) return super.tick()
        if (!applyVerdict(level() as ServerLevel)) return
        super.tick()
    }

    /** 依 [tick] 的檢查處理，不推進。 */
    override fun recheckManagement(level: ServerLevel) {
        applyVerdict(level)
    }

    /**
     * 檢查舞台並設定確認狀態或移除自己，見 [tick]。
     *
     * @param level 實體所在的伺服器世界。
     * @return 確認、可以照常推進時為 true。
     */
    private fun applyVerdict(level: ServerLevel): Boolean {
        val valid = managedTableId != null &&
            points.size in SUPPORTED_DICE_COUNTS &&
            endGameTime - revealGameTime == DiceRollAnimationSpec.EXTRA_VIEWING_TICKS.toLong()
        val verdict = if (valid) DiceRollDisplay.verdict(rollKey, endGameTime, level.gameTime, DiceRollDisplay.activeRolls(level)) else DisplayVerdict.Discard
        return when (verdict) {
            DisplayVerdict.Confirm -> {
                if (!displayConfirmed) entityData.set(DISPLAY_CONFIRMED, true)
                true
            }
            DisplayVerdict.Discard -> {
                discard()
                false
            }
            DisplayVerdict.Wait -> false
        }
    }

    /** 初始化 client/server 同步欄位。 */
    /** 客戶端套用確認狀態時通知開發工具的探針，見 [ServerConfirmedDisplay.confirmationSynced]。 */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == DISPLAY_CONFIRMED) ServerConfirmedDisplay.confirmationSynced(this, displayConfirmed)
    }

    override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(TABLE_ID, "")
        data.define(POINTS, "")
        data.define(REVEAL_GAME_TIME, 0L)
        data.define(END_GAME_TIME, 0L)
        data.define(DISPLAY_CONFIRMED, false)
    }

    /** 從世界存檔還原完整擲骰結果時間線與所屬投擲。確認不寫入存檔，載入後為未確認。 */
    override fun readAdditionalSaveData(nbt: CompoundTag) {
        rollKey = DiceRollDisplay.readRollKey(nbt)
        entityData.set(DISPLAY_CONFIRMED, false)
        entityData.set(TABLE_ID, ManagedTableNbt.read(nbt)?.toString().orEmpty())
        entityData.set(POINTS, nbt.getString(NBT_KEY_POINTS))
        entityData.set(REVEAL_GAME_TIME, nbt.getLong(NBT_KEY_REVEAL_GAME_TIME))
        entityData.set(END_GAME_TIME, nbt.getLong(NBT_KEY_END_GAME_TIME))
        TableBusySourceEvents.refresh(this)
    }

    /** 將完整擲骰結果時間線與所屬投擲寫入世界存檔。 */
    override fun addAdditionalSaveData(nbt: CompoundTag) {
        DiceRollDisplay.writeRollKey(nbt, rollKey)
        ManagedTableNbt.write(nbt, managedTableId)
        nbt.putString(NBT_KEY_POINTS, entityData[POINTS])
        nbt.putLong(NBT_KEY_REVEAL_GAME_TIME, revealGameTime)
        nbt.putLong(NBT_KEY_END_GAME_TIME, endGameTime)
    }

    companion object {
        /** 足以涵蓋三顆放大骰子結果面板的追蹤寬度。 */
        const val WIDTH: Float = 3.0f

        /** 足以涵蓋結果面板的追蹤高度。 */
        const val HEIGHT: Float = 2.0f

        /** 結果舞台在桌面上方的世界高度。 */
        const val HEIGHT_ABOVE_TABLETOP: Double = 1.15

        /** 面板淡入所需 tick。 */
        const val FADE_IN_TICKS: Double = 5.0

        /** 面板淡出所需 tick。 */
        const val FADE_OUT_TICKS: Double = 7.0

        /** 支援的骰子數量。 */
        private val SUPPORTED_DICE_COUNTS: IntRange = 2..3

        /** 合法骰子點數。 */
        private val VALID_POINT_RANGE: IntRange = 1..6

        /** 世界存檔中的點數序列 key。 */
        private const val NBT_KEY_POINTS = "Points"

        /** 世界存檔中的揭示時間 key。 */
        private const val NBT_KEY_REVEAL_GAME_TIME = "RevealGameTime"

        /** 世界存檔中的結束時間 key。 */
        private const val NBT_KEY_END_GAME_TIME = "EndGameTime"

        /** 同步桌子 ID。 */
        private val TABLE_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(DiceRollPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 同步逗號分隔的骰子點數。 */
        private val POINTS: EntityDataAccessor<String> =
            SynchedEntityData.defineId(DiceRollPresentationEntity::class.java, EntityDataSerializers.STRING)

        /** 同步揭示時間。 */
        private val REVEAL_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(DiceRollPresentationEntity::class.java, EntityDataSerializers.LONG)

        /** 同步伺服器是否已確認所屬投擲。 */
        private val DISPLAY_CONFIRMED: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(DiceRollPresentationEntity::class.java, EntityDataSerializers.BOOLEAN)

        /** 同步結束時間。 */
        private val END_GAME_TIME: EntityDataAccessor<Long> =
            SynchedEntityData.defineId(DiceRollPresentationEntity::class.java, EntityDataSerializers.LONG)
    }
}
