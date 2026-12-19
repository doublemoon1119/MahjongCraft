package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest

/**
 * 呈現給玩家的結算。不倒牌時結算也不列出贏家的手牌。
 *
 * @param revealsWinnerHands 是否列出贏家的手牌。
 * @param includesWinnerDetails 是否列出贏家詳情。
 * @return 結算請求。
 */
internal fun WinSettlementPresentationRequest.shownAs(revealsWinnerHands: Boolean, includesWinnerDetails: Boolean): WinSettlementPresentationRequest = copy(
    includesWinnerDetails = includesWinnerDetails,
    winners = if (revealsWinnerHands) winners else winners.map { it.copy(standingTileIds = emptyList(), melds = emptyList()) },
)
