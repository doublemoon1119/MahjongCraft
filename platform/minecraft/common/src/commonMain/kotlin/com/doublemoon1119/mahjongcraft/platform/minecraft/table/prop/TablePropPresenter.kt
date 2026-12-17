package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.CenterReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid
/**
 * 將規則描述的桌面物件同步到 Minecraft 世界的版本 adapter 邊界。
 *
 * 採差量同步：身分、內容、落點與朝向相符的物件原樣保留。完整場景通過驗證後才替換變動物件。
 * 無法完整呈現時清除失效顯示並回報，不留下部分成功結果。
 */
interface TablePropPresenter {
    /** 清除伺服器 session 的桌中央預約與暫存狀態。session 開始與結束時都會呼叫。 */
    fun resetSession() = Unit

    /**
     * 登記一份待生效的桌中央預約。待生效的預約不影響擺放。
     *
     * @param reservation 預約。
     */
    fun reserveCenterPending(reservation: CenterReservation) = Unit

    /**
     * 讓待生效的預約生效：之後這一場的擺放不在桌中央放規則桌面物件，並立即移除這一場已在桌中央的物件。
     *
     * @param reservation 預約。
     * @return 預約已生效時為 `true`。預約沒有登記或已釋放時為 `false`。
     */
    fun activateCenter(reservation: CenterReservation): Boolean = false

    /**
     * 釋放一份預約，待生效或已生效都可以。
     *
     * @param reservation 預約。
     * @return 釋放的是已生效的預約，且這張桌子已沒有同一場其他生效中的預約時為 `true`；這時那一場桌中央的物件需要重擺。
     */
    fun releaseCenter(reservation: CenterReservation): Boolean = false

    /**
     * 桌子是否有 [matchId] 這一場生效中的桌中央預約；有時這一場的擺放會避開桌中央。別場的預約不算。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 場次。
     * @return 有這一場生效中的預約時為 `true`。
     */
    fun hasActiveCenterReservation(tableId: Uuid, matchId: Uuid): Boolean = false

    /**
     * 把指定桌子的規則桌面物件同步為 [presentation] 描述的完整清單。
     *
     * @param presentation 桌子目前應有的完整規則物件清單。
     * @return 同步處理結果。
     */
    fun present(presentation: TablePropPresentation): TablePropPresentationResult

    /**
     * 清除這一場的規則桌面物件。
     *
     * 只移除擁有者是 [matchId] 的 entity；別場的 entity 留給它們自己的擁有者判斷移除。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int

    /**
     * 對局移除後丟棄 [matchId] 這一場在記憶體中的紀錄，不動世界中的實體（它們依擁有者自行退休）。
     *
     * @param tableId 麻將桌 UUID。
     * @param matchId 被移除的場次。
     */
    fun forgetMatch(tableId: Uuid, matchId: Uuid) = Unit

    /**
     * 清除這張桌子的全部規則桌面物件。
     *
     * 不分場次移除這張桌子的全部 entity。只在桌子本身確定被拆除或替換時使用。
     *
     * @param tableId 麻將桌 UUID。
     * @param tableLocation 麻將桌目前位置。
     * @return 實際移除的 entity 數量。
     */
    fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int
}

/**
 * 比對目標清單與桌上既有物件。
 *
 * 每個既有物件最多對應一個目標。無法辨識身分（[targetOf] 回傳 null）的既有物件一律視為多餘。
 *
 * @param targets 桌上應有的全部物件落點。
 * @param existing 桌上目前由這張桌子管理的物件。
 * @param targetOf 讀出既有物件目前的身分與落點。
 * @return 需要生成的目標與需要移除的既有物件。
 */
fun <T> planTablePropSync(
    targets: List<TablePropTarget>,
    existing: List<T>,
    targetOf: (T) -> TablePropTarget?,
): TablePropSyncPlan<T> {
    val unmatched = existing.mapNotNull { entry -> targetOf(entry)?.let { entry to it } }.toMutableList()
    val unidentified = existing.filter { entry -> targetOf(entry) == null }
    val missing = targets.filter { target ->
        val index = unmatched.indexOfFirst { (_, current) -> target.matches(current) }
        if (index >= 0) {
            unmatched.removeAt(index)
            false
        } else {
            true
        }
    }
    return TablePropSyncPlan(
        missing = missing,
        surplus = unidentified + unmatched.map { (entry, _) -> entry },
    )
}
