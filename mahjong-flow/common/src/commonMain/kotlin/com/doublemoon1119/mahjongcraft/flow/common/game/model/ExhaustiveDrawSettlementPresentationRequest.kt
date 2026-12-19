package com.doublemoon1119.mahjongcraft.flow.common.game.model

/**
 * 平台無關的統一流局結算呈現請求。
 *
 * @property reasonId 規則提供的完整流局原因 ID。
 * @property players 依固定座位順序排列的玩家結算資料。
 * @property afterWins 本局有人胡牌後繼續打、之後才摸完牌牆時為 true。這時本局不算流局，面板標題改為本局結束。
 * @property earlierWinSettlements 本局的胡牌留到本局結束才列出的完整結算，依胡牌先後排列。平台須在這次結算之前依序呈現。
 */
data class ExhaustiveDrawSettlementPresentationRequest(
    val reasonId: String,
    val players: List<ExhaustiveDrawSettlementPlayerPresentation>,
    val afterWins: Boolean,
    val earlierWinSettlements: List<WinSettlementPresentationRequest>,
) {
    /** 流局專屬玩家資料投影出的共用分數排行呈現。 */
    val scoreRanking: ScoreRankingPresentation = ScoreRankingPresentation(players.map(ExhaustiveDrawSettlementPlayerPresentation::ranking))
}
