package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game

/**
 * 是否與 [other] 是同一場地、同一場次的同一局。
 *
 * @param other 要比較的對局。
 * @return 場地、場次、局序與開局世代都相同時為 true。
 */
internal fun Game.isSameRoundAs(other: Game): Boolean = id == other.id &&
    matchId == other.matchId &&
    tableState.roundSerial == other.tableState.roundSerial &&
    openingGeneration == other.openingGeneration
