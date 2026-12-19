package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 建立一次胡牌的結算，供測試辨認不同的結算。
 *
 * @param table 提供玩家與分數的桌況。
 * @param ruleModuleId 結算所屬的規則模組。
 * @param outcomeId 和牌結果 ID，用來區分不同的結算。
 * @return 第一位玩家胡牌、分數不變的結算。
 */
internal fun testWinSettlement(table: TableState, ruleModuleId: String, outcomeId: String): WinSettlementPresentationRequest {
    val players = table.players
    return WinSettlementPresentationRequest(
        outcomeId = outcomeId,
        ruleModuleId = ruleModuleId,
        isTsumo = true,
        winners = listOf(
            element = WinSettlementWinnerPresentation(
                playerId = players.first().id,
                seatIndex = 0,
                responsiblePlayerId = null,
                totalScore = 0,
                standingTileIds = emptyList(),
                melds = emptyList(),
                winningTileId = null,
                detailFields = emptyList(),
            ),
        ),
        ranking = ScoreRankingPresentation(
            players = players.mapIndexed { index, player ->
                ScoreRankingPlayer(
                    playerId = player.id,
                    seatIndex = index,
                    isAi = false,
                    previousScore = player.score,
                    currentScore = player.score,
                    previousRank = index + 1,
                    currentRank = index + 1,
                )
            },
        ),
    )
}
