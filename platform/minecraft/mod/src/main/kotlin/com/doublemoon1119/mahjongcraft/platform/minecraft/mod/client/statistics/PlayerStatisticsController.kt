package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 對局數據畫面的條件與查詢。查詢途中改變條件時，等這次查詢結束後以最新的條件再查詢，只顯示最後的結果。
 * 查詢失敗時保留上一次的內容，條件也回到這份內容的條件。
 *
 * @property query 送出查詢的邊界。
 * @property scope 所屬瀏覽的主執行緒作用域。
 */
internal class PlayerStatisticsController(
    private val query: ClientPlayerStatisticsQuery,
    private val scope: CoroutineScope,
) {
    /** 目前的內容。 */
    var state = PlayerStatisticsState()
        private set

    /** 目前內容的條件。還沒有內容時為 null。 */
    private var loadedConditions: PlayerStatisticsConditions? = null

    /** 進行中的查詢。 */
    private var loading: Job? = null

    /**
     * 改變條件並重新查詢。條件沒有改變時不做事。
     *
     * @param conditions 新的條件。
     */
    fun select(conditions: PlayerStatisticsConditions) {
        if (conditions == state.conditions) return
        state = state.copy(conditions = conditions)
        refresh()
    }

    /** 以目前的條件重新查詢。 */
    fun refresh() {
        state = state.copy(status = HistoryBrowseStatus.Loading)
        if (loading?.isActive == true) return
        loading = scope.launch {
            var answer = query.query { state.conditions }
            while (answer.first != state.conditions) answer = query.query { state.conditions }
            state = when (val result = answer.second) {
                is PlayerStatisticsResult.Failed -> state.copy(conditions = loadedConditions ?: state.conditions, status = HistoryBrowseStatus.Failed(result.reason))
                is PlayerStatisticsResult.Loaded -> PlayerStatisticsState(
                    // 沒有指定規則時改為伺服器選的規則，之後改變其他條件仍查詢同一個規則。
                    conditions = state.conditions.copy(ruleModuleId = result.response.ruleModuleId ?: state.conditions.ruleModuleId),
                    status = HistoryBrowseStatus.Ready,
                    response = result.response,
                ).also { loadedConditions = it.conditions }
            }
        }
    }
}
