package com.doublemoon1119.mahjongcraft.logic.table.setup

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.PlayerDraw
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.internal.drawFromLiveWall
/**
 * 讓莊家在局首的規則處理之前，先從活牌摸開門的第一張牌，並套用 [module] 的摸牌反應（[MahjongRuleModule.onPlayerDrew]）。
 *
 * 供要求莊家先摸牌、再處理局首事項的規則使用，例如先摸牌再依序補花。只有輪到莊家且在等摸牌階段時才摸。
 *
 * @param module 本局的規則模組。
 * @return 摸牌結果。不是輪到莊家摸牌或活牌已經摸完時為 null。
 */
fun TableState.drawDealerOpeningTile(module: MahjongRuleModule<*>): PlayerDraw? {
    if (turnPhase != TurnPhase.AwaitingDraw || currentPlayerIndex != dealerIndex) return null
    val draw = drawFromLiveWall(dealerPlayerId) ?: return null
    val dealer = draw.tableState.players[dealerIndex]
    val reacted = dealer.copy(components = module.onPlayerDrew(dealer).applyTo(dealer.components, BuiltInComponentOwners.PLAYER))
    return draw.copy(tableState = draw.tableState.copy(players = draw.tableState.players.map { if (it.id == dealer.id) reacted else it }))
}
