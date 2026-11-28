package com.doublemoon1119.mahjongcraft.flow.server.game.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryResultSummary

/** 將已保存的終局事實投影為查詢可用的分數與名次，不重新排名。 */
object HistoryResultProjector {
    /**
     * 讀取終局事實記下的分數與名次。名次是終局當下由規則算出的結果，不因規則日後更新而改變。
     *
     * @param events 同一場對局依序保存的權威事件。
     * @return 開局玩家依座位順序的終局結果：
     *   - 缺少開局或終局事實時為空清單。
     *   - 終局事實沒有某位玩家的分數或名次時，該欄為 null。
     */
    fun project(events: List<HistoryOutboxEvent>): List<HistoryResultSummary> {
        val opening = events.asSequence()
            .map { it.fact }
            .filterIsInstance<HistoryFact.MatchStarted>()
            .firstOrNull()
            ?: return emptyList()
        val completed = events.asSequence()
            .map { it.fact }
            .filterIsInstance<HistoryFact.MatchCompleted>()
            .lastOrNull()
            ?: return emptyList()
        return opening.tableState.players.map { player ->
            HistoryResultSummary(
                playerId = player.id,
                finalScore = completed.finalScoresByPlayerId[player.id],
                finalRank = completed.finalRanksByPlayerId[player.id],
            )
        }
    }
}
