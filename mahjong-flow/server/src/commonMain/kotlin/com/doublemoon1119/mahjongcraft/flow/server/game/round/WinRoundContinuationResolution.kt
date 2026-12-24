package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.server.game.step.ResolvedWinContinuation
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 胡牌即時結算後，判定本局後續的一組凍結的 resolver。
 *
 * - [WinRoundContinuationResolverRegistry] 是擴充登記的那一組。
 * - 呼叫端也可以把登記的那一組加上額外的 resolver，組成另一組判定，兩者的判定規則相同。
 */
interface WinRoundContinuationResolution {
    /**
     * 依 [ruleModule] 解析本次胡牌後的權威決策。
     *
     * - 只判定 [ruleModule] 的 resolver，依優先序由高到低，同優先序依完整登記鍵排序。
     * - 第一個非 null 的結果生效；resolver 拋出的例外照常往外傳。
     *
     * @param context 胡牌即時結算後的流程情境。
     * @param ruleModule 目前對局使用的規則模組。
     * @return 第一個成立的後續決策與作出判定的 resolver 指定的和牌張牌區。沒有 resolver 成立時為 [WinRoundDirective.EndRound]。
     */
    fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): ResolvedWinContinuation
}
