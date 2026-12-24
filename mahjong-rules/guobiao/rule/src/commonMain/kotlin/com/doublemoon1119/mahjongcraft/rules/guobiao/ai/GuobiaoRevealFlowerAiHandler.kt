package com.doublemoon1119.mahjongcraft.rules.guobiao.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionCommandCandidate
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiHandler
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoRevealFlowerCommand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/** 國標麻將補花動作的 AI action handler，產生一個移出手中花牌的候選。每張花牌都算一番，補哪一張沒有差別。 */
object GuobiaoRevealFlowerAiHandler : ExtensionGameActionAiHandler<GuobiaoGameAction.RevealFlower> {
    override fun createCandidates(
        action: GuobiaoGameAction.RevealFlower,
        context: AiDecisionContext,
        module: MahjongRuleModule<*>,
    ): List<ExtensionCommandCandidate> {
        val hand = context.snapshot.players.first { it.id == context.selfId }.hand
        val flower = (listOfNotNull(hand.lastDrawn) + hand.standingTiles).firstOrNull { it.tile?.let(GuobiaoTileTypes::isFlower) == true } ?: return emptyList()
        return listOf(
            element = ExtensionCommandCandidate(
                command = GameCommand.Extension(GuobiaoRevealFlowerCommand),
                declaration = GameAction.Extension(action),
                setAsideTileId = flower.id,
            ),
        )
    }
}
