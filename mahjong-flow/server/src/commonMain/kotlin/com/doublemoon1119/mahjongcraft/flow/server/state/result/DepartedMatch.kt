package com.doublemoon1119.mahjongcraft.flow.server.state.result

import kotlin.uuid.Uuid

/**
 * 一筆權威交易中離開場地的場次：場地的對局被移除，或換成另一個場次。
 *
 * @property venueId 場地。
 * @property matchId 離開的場次。
 * @property venueHasGame 交易之後場地是否仍有對局（換成另一場時為 true）。
 */
data class DepartedMatch(
    val venueId: Uuid,
    val matchId: Uuid,
    val venueHasGame: Boolean,
)
