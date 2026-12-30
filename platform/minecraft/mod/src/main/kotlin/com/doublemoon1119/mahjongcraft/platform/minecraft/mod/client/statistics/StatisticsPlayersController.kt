package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 可以查看對局數據的其他玩家清單。查詢途中改變搜尋文字時，等這次查詢結束後以最新的文字再查詢，只顯示最後的結果。
 *
 * @property query 送出查詢的邊界。
 * @property scope 所屬瀏覽的主執行緒作用域。
 */
internal class StatisticsPlayersController(
    private val query: ClientPlayerStatisticsQuery,
    private val scope: CoroutineScope,
) {
    /** 查詢進度。 */
    var status: HistoryBrowseStatus = HistoryBrowseStatus.Idle
        private set

    /** 最近取得的玩家。查詢失敗時為空。 */
    var players: List<StatisticsPlayerRowDto> = emptyList()
        private set

    /** 搜尋文字。 */
    private var nameQuery = ""

    /** 進行中的查詢。 */
    private var loading: Job? = null

    /**
     * 尋找玩家。空白時列出線上玩家。
     *
     * @param nameQuery 名稱的一部分。
     */
    fun search(nameQuery: String) {
        this.nameQuery = nameQuery
        status = HistoryBrowseStatus.Loading
        if (loading?.isActive == true) return
        loading = scope.launch {
            var answer = query.findPlayers { this@StatisticsPlayersController.nameQuery }
            while (answer.first != this@StatisticsPlayersController.nameQuery && !answer.second.endsQuerying) answer = query.findPlayers { this@StatisticsPlayersController.nameQuery }
            status = when (val result = answer.second) {
                is PlayerStatisticsResult.Failed -> HistoryBrowseStatus.Failed(result.reason).also { players = emptyList() }
                is PlayerStatisticsResult.Loaded -> HistoryBrowseStatus.Ready.also { players = result.response }
            }
        }
    }
}
