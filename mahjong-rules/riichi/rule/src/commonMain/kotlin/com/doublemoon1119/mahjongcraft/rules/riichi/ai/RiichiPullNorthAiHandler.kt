package com.doublemoon1119.mahjongcraft.rules.riichi.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionCommandCandidate
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiHandler
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiPullNorthCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction

/**
 * 三人日麻拔北動作的 AI action handler。
 *
 * 產生一個移出手中北的候選。要拔哪一張北由規則決定，評估時北與北之間沒有差別。
 */
object RiichiPullNorthAiHandler : ExtensionGameActionAiHandler<RiichiGameAction.PullNorth> {
    override fun createCandidates(
        action: RiichiGameAction.PullNorth,
        context: AiDecisionContext,
        module: MahjongRuleModule<*>,
    ): List<ExtensionCommandCandidate> {
        val hand = context.snapshot.players.first { it.id == context.selfId }.hand
        val north = hand.lastDrawn?.takeIf { it.tile == Tile.Honor.North }
            ?: hand.standingTiles.firstOrNull { it.tile == Tile.Honor.North }
            ?: return emptyList()
        return listOf(
            element = ExtensionCommandCandidate(
                command = GameCommand.Extension(RiichiPullNorthCommand),
                declaration = GameAction.Extension(action),
                setAsideTileId = north.id,
            ),
        )
    }
}
