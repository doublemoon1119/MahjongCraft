package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.roundRanksByPlayer
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 列出每位玩家結算前後的分數與名次。
 *
 * @param previousState 結算前的權威桌況。
 * @param currentState 結算後的權威桌況。
 * @param module 本局使用的規則模組。
 * @param aiPlayerIds 由 AI 操控的玩家識別碼。
 * @return 依座位索引排列的分數與名次。
 */
internal fun scoreRankingPlayers(
    previousState: TableState,
    currentState: TableState,
    module: MahjongRuleModule<*>,
    aiPlayerIds: Set<Uuid>,
): List<ScoreRankingPlayer> {
    val previousRanks = roundRanksByPlayer(previousState, module)
    val currentRanks = roundRanksByPlayer(currentState, module)
    return currentState.players.mapIndexed { seatIndex, player ->
        ScoreRankingPlayer(
            playerId = player.id,
            seatIndex = seatIndex,
            isAi = player.id in aiPlayerIds,
            previousScore = previousState.players.first { it.id == player.id }.score,
            currentScore = player.score,
            previousRank = previousRanks.getValue(player.id),
            currentRank = currentRanks.getValue(player.id),
        )
    }
}
