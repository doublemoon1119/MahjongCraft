package com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.PostActionExhaustiveDrawResolver
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds

/** 在捨牌反應結束後判定已啟用的台灣麻將四風連打。 */
class TaiwanFourWindsResolver : PostActionExhaustiveDrawResolver {
    override val id: String = TaiwanExhaustiveDrawReason.FourWinds.id
    override val ruleModuleId: String = TaiwanRuleModuleIds.TAIWAN
    override val priority: Int = 100

    override fun resolve(
        context: CompletedGameActionContext,
        ruleModule: MahjongRuleModule<*>,
    ): ExhaustiveDrawReason? {
        val taiwanModule = ruleModule as? TaiwanRuleModule ?: return null
        if (context.action !is GameAction.Discard) return null
        return taiwanModule.resolveFourWinds(context.tableState)
    }
}
