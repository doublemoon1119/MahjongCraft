package com.doublemoon1119.mahjongcraft.rules.riichi.flow.server

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.PostActionExhaustiveDrawResolver
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiFamilyRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds

/**
 * 在槓後補摸與嶺上自摸機會結束後的第一張捨牌完成時判定日麻四槓散了。
 *
 * @property ruleModuleId 套用的日麻系列規則模組（四人或三人）。
 */
class RiichiSuukanNagareResolver(
    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI,
) : PostActionExhaustiveDrawResolver {
    override val id: String = RiichiExhaustiveDrawReason.SuukanNagare.id
    override val priority: Int = 100

    override fun resolve(context: CompletedGameActionContext, ruleModule: MahjongRuleModule<*>): ExhaustiveDrawReason? {
        val riichiModule = ruleModule as? RiichiFamilyRuleModule<*> ?: return null
        if (context.action !is GameAction.Discard) return null
        val actor = context.tableState.players.firstOrNull { it.id == context.actorPlayerId } ?: return null
        val actionsBeforeDiscard = actor.actionHistory
            .takeIf { it.lastOrNull() == context.action }
            ?.dropLast(1)
            ?: return null
        var actionsBeforeDraw = if (actionsBeforeDiscard.lastOrNull() == RIICHI_GAME_ACTION) {
            actionsBeforeDiscard.dropLast(1)
        } else {
            actionsBeforeDiscard
        }
        // 槓之後接著拔北再補牌，仍算是槓後的第一張捨牌。
        while (actionsBeforeDraw.lastOrNull() == GameAction.Draw && actionsBeforeDraw.getOrNull(actionsBeforeDraw.lastIndex - 1) == RIICHI_PULL_NORTH_GAME_ACTION) {
            actionsBeforeDraw = actionsBeforeDraw.dropLast(2)
        }
        if (actionsBeforeDraw.lastOrNull() != GameAction.Draw || actionsBeforeDraw.getOrNull(actionsBeforeDraw.lastIndex - 1) !is GameAction.Kan) {
            return null
        }
        return riichiModule.resolveSuukanNagare(context.tableState)
    }
}
