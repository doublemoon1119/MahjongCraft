package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleComponentChecker
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 把一張手牌放到牌河，並套用規則對捨牌的處理。
 *
 * @property componentRegistry 正式組件定義與純效果來源。
 */
internal class DiscardPlacement(private val componentRegistry: ComponentRegistry) {
    /**
     * 把牌打到牌河。牌進入牌河後呼叫 [MahjongRuleModule.onPlayerDiscarded]，讓規則更新捨牌造成的規則狀態。
     *
     * @param state 捨牌前的桌況。
     * @param player 捨牌的玩家。
     * @param tile 打出的牌。
     * @param remainingHand 打出後的手牌。
     * @param module 對局採用的規則模組。
     * @return 捨牌後的玩家。
     */
    fun place(
        state: TableState,
        player: MahjongPlayer,
        tile: IdentifiedTile,
        remainingHand: Hand,
        module: MahjongRuleModule<*>,
    ): MahjongPlayer {
        val ruleComponents = RuleComponentChecker(componentRegistry, module.id)
        val withDiscard = player
            .copy(hand = remainingHand, discardPile = player.discardPile.discardTile(tile))
            .recordAction(GameAction.Discard(tile.id))
        val stateWithDiscard = ruleComponents.initializeCreatedRecords(
            before = state,
            after = state.copy(
                players = state.players.map { if (it.id == player.id) withDiscard else it },
                discardOrder = state.discardOrder + tile.id,
            ),
            source = "Discard",
        )
        val discardedPlayer = stateWithDiscard.players.first { it.id == player.id }
        return ruleComponents.applyPlayerPatch(
            tableState = stateWithDiscard,
            player = discardedPlayer,
            patch = module.onPlayerDiscarded(discardedPlayer),
            source = "onPlayerDiscarded",
        )
    }
}
