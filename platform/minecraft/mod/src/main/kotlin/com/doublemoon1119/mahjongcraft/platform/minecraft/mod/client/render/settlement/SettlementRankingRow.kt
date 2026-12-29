package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementRankingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ScoreRankingAnimation

/**
 * 排名頁這一刻的一列。
 *
 * @property player 這一列的玩家。
 * @property rank 顯示的名次。
 * @property score 顯示的分數。
 * @property delta 顯示的分數變化。
 * @property offset 相對第一列的位置，以列數計。
 */
internal data class SettlementRankingRow(
    val player: SettlementRankingSnapshot,
    val rank: Int,
    val score: Int,
    val delta: Long,
    val offset: Float,
) {
    companion object {
        /**
         * 所有玩家這一刻的排名列，依出現的順序（結算前名次）排列。
         *
         * 換名次途中，交錯的兩列按交錯的進度計入彼此的位置，位置連續變化。
         *
         * @param players 排名面板上的玩家。
         * @param progress 分數與名次變化的進度，0 到 1。
         * @return 每位玩家的一列。
         */
        fun of(players: List<SettlementRankingSnapshot>, progress: Double): List<SettlementRankingRow> {
            val rows = ScoreRankingAnimation.rows(ScoreRankingPresentation(players.map { it.toRankingPlayer() }), progress)
            val ranks = ScoreRankingAnimation.liveRanks(rows)
            val playersById = players.associateBy { parseCanonicalUuid(it.playerId) }
            return rows.sortedBy { it.player.previousRank }.map { row ->
                SettlementRankingRow(
                    player = playersById.getValue(row.player.playerId),
                    rank = ranks.getValue(row.player.playerId),
                    score = row.score,
                    delta = row.delta,
                    offset = rows.filter { it !== row }.sumOf { (row.position - it.position).coerceIn(0.0, 1.0) }.toFloat(),
                )
            }
        }

        /**
         * 轉成共用排名動畫的玩家資料。
         *
         * @receiver 排名面板上的玩家。
         * @return 含分數與名次變化的動畫資料。
         */
        private fun SettlementRankingSnapshot.toRankingPlayer(): ScoreRankingPlayer = ScoreRankingPlayer(
            playerId = parseCanonicalUuid(playerId),
            seatIndex = seatIndex,
            isAi = isAi,
            previousScore = previousScore,
            currentScore = currentScore,
            previousRank = previousRank,
            currentRank = currentRank,
        )
    }
}
