@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid

/**
 * 一次性的桌上表演實體：結算舞台、和牌展示與特效、聲音時間線。只在伺服器確認它的表演識別碼仍有效後才顯示與推進。
 *
 * - 生成者以 [bindPresentation] 寫入表演識別碼並確認。識別碼與確認的依據見 [ActiveTablePresentations]。
 * - 伺服器每個 tick 先依 [TablePresentationDisplay.verdict] 處理，見 [tick]。
 * - 從存檔載入、或伺服器停止追蹤後再追蹤時是未確認；客戶端不繪製未確認的實體。
 *
 * @param type 此實體的種類。
 * @param world 此實體所屬的世界。
 */
abstract class TablePresentationEntity(
    type: EntityType<out TablePresentationEntity>,
    world: Level,
) : SimpleAnimatedMahjongEntity(type, world),
    TableOwnedPresentationEntity,
    RecheckedManagedEntity,
    ServerConfirmedDisplayEntity {
    /** 所屬的表演識別碼。缺少或損壞時為 null。只在伺服器使用。 */
    private var presentationKey: Uuid? = null

    /** 伺服器已確認這個表演仍有效，客戶端只繪製已確認的實體。 */
    val displayConfirmed: Boolean
        get() = entityData[DISPLAY_CONFIRMED]

    /**
     * 截止時間（不含）：到了這個世界時間一律移除，世界服務無法取得時也一樣。
     *
     * @return 截止時間。資料不完整時為 null，實體移除。
     */
    protected abstract fun presentationDeadlineGameTime(): Long?

    /**
     * 定義子類別自己的同步資料。
     *
     * @param data 同步資料的定義入口。
     */
    protected abstract fun definePresentationData(data: SyncedDataDefiner)

    /**
     * 寫入表演識別碼並確認，由生成者在加入世界之前呼叫。
     *
     * @param key 生成者取得的表演識別碼。
     */
    fun bindPresentation(key: Uuid) {
        check(!level().isClientSide) { "Table presentations must be bound by the server" }
        presentationKey = key
        entityData.set(DISPLAY_CONFIRMED, true)
    }

    /**
     * 是否屬於 [key] 這個表演。只在伺服器使用。
     *
     * @param key 表演識別碼。
     * @return 綁定的表演識別碼等於 [key] 時為 true。
     */
    fun isBoundTo(key: Uuid): Boolean = presentationKey == key

    override fun resetDisplayConfirmation() {
        entityData.set(DISPLAY_CONFIRMED, false)
    }

    /**
     * 伺服器先依 [TablePresentationDisplay.verdict] 處理，再推進動畫佇列（包括播放聲音）：
     *
     * - 確認：設為已確認並照常推進。
     * - 移除：移除，不推進。
     * - 等待：設回未確認，不推進。
     */
    override fun tick() {
        if (!level().isClientSide && !applyVerdict(level() as ServerLevel)) return
        super.tick()
    }

    /** 依 [TablePresentationDisplay.verdict] 處理（同 [tick]），不推進動畫。 */
    override fun recheckManagement(level: ServerLevel) {
        applyVerdict(level)
    }

    /**
     * 依 [TablePresentationDisplay.verdict] 設定確認狀態或移除自己。
     *
     * @param level 實體所在的伺服器世界。
     * @return 確認、可以照常推進時為 true。
     */
    private fun applyVerdict(level: ServerLevel): Boolean {
        val verdict = TablePresentationDisplay.verdict(
            tableId = managedTableId,
            key = presentationKey,
            deadlineGameTime = presentationDeadlineGameTime(),
            gameTime = level.gameTime,
            active = TablePresentationDisplay.activePresentations(level),
        )
        return when (verdict) {
            DisplayVerdict.Confirm -> {
                if (!displayConfirmed) entityData.set(DISPLAY_CONFIRMED, true)
                true
            }
            DisplayVerdict.Discard -> {
                discard()
                false
            }
            DisplayVerdict.Wait -> {
                if (displayConfirmed) entityData.set(DISPLAY_CONFIRMED, false)
                false
            }
        }
    }

    /** 客戶端套用確認狀態時通知開發工具的探針，見 [ServerConfirmedDisplay.confirmationSynced]。 */
    override fun onSyncedDataUpdated(data: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(data)
        if (data == DISPLAY_CONFIRMED) ServerConfirmedDisplay.confirmationSynced(this, displayConfirmed)
    }

    final override fun defineSyncedData(data: SyncedDataDefiner) {
        data.define(DISPLAY_CONFIRMED, false)
        definePresentationData(data)
    }

    /**
     * 從存檔讀取表演識別碼，並設為未確認。由子類別的 `readAdditionalSaveData` 呼叫。
     *
     * @param nbt 實體存檔。
     */
    protected fun readPresentation(nbt: CompoundTag) {
        presentationKey = TablePresentationDisplay.readKey(nbt)
        entityData.set(DISPLAY_CONFIRMED, false)
    }

    /**
     * 把表演識別碼寫入存檔。確認不寫入。由子類別的 `addAdditionalSaveData` 呼叫。
     *
     * @param nbt 實體存檔。
     */
    protected fun writePresentation(nbt: CompoundTag) {
        TablePresentationDisplay.writeKey(nbt, presentationKey)
    }

    private companion object {
        /** 伺服器已確認這個表演仍有效。 */
        val DISPLAY_CONFIRMED: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(TablePresentationEntity::class.java, EntityDataSerializers.BOOLEAN)
    }
}

/**
 * 一次性桌上表演的確認規則、執行期間查詢與存檔欄位。
 *
 * - 確認的依據是 [ActiveTablePresentations]，透過與 [ManagedEntityOwnership] 相同的世界執行期間查詢取得。
 * - 識別碼是讀檔後等待接手判斷的候選（[ActiveTablePresentations.isCandidate]）時，先於截止時間判斷而等待，不確認也不移除：
 *   截止時間在等待期間到了也留著，否則桌子的保存名單少了它而改為重建。判斷之後才照截止時間移除。
 * - 其餘情況截止時間先於有效性判斷：到了截止時間一律移除，世界服務無法取得時也一樣。
 */
internal object TablePresentationDisplay {
    /** 表演識別碼的存檔鍵。 */
    private const val NBT_KEY_PRESENTATION_KEY = "TablePresentationKey"

    /**
     * 判斷表演實體這個 tick 的處理。
     *
     * @param tableId 所屬桌子。缺少或損壞時為 null。
     * @param key 表演識別碼。缺少或損壞時為 null。
     * @param deadlineGameTime 截止時間（不含）。資料不完整時為 null。
     * @param gameTime 目前的世界時間。
     * @param active 各張桌子目前的表演識別碼。世界執行期間的服務無法取得時為 null。
     * @return 處理方式。
     */
    fun verdict(tableId: Uuid?, key: Uuid?, deadlineGameTime: Long?, gameTime: Long, active: ActiveTablePresentations?): DisplayVerdict = when {
        tableId == null || key == null || deadlineGameTime == null -> DisplayVerdict.Discard
        active?.isCandidate(tableId, key) == true -> DisplayVerdict.Wait
        gameTime >= deadlineGameTime -> DisplayVerdict.Discard
        active == null -> DisplayVerdict.Wait
        active.isActive(tableId, key) -> DisplayVerdict.Confirm
        else -> DisplayVerdict.Discard
    }

    /**
     * 取得實體所在伺服器的 [ActiveTablePresentations]。
     *
     * @param level 實體所在的伺服器世界。
     * @return 各張桌子目前的表演識別碼。沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun activePresentations(level: ServerLevel): ActiveTablePresentations? = GlobalContext.get().get<WorldRuntimeHolder>().find(level.server, WorldEntryKind.BUSINESS)?.services?.activeTablePresentations

    /**
     * 讀取表演識別碼。
     *
     * @param nbt 實體存檔。
     * @return 識別碼。缺少、型別錯誤或內容無效時為 null。
     */
    fun readKey(nbt: CompoundTag): Uuid? {
        if (!nbt.contains(NBT_KEY_PRESENTATION_KEY, Tag.TAG_STRING.toInt())) return null
        return try {
            parseCanonicalUuid(nbt.getString(NBT_KEY_PRESENTATION_KEY))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * 寫入或清除表演識別碼。
     *
     * @param nbt 實體存檔。
     * @param key 識別碼。null 時移除欄位。
     */
    fun writeKey(nbt: CompoundTag, key: Uuid?) {
        if (key == null) nbt.remove(NBT_KEY_PRESENTATION_KEY) else nbt.putString(NBT_KEY_PRESENTATION_KEY, key.toString())
    }
}
