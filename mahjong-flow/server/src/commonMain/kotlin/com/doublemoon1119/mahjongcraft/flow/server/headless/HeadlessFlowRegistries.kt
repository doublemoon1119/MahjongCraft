package com.doublemoon1119.mahjongcraft.flow.server.headless

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry

/**
 * [HeadlessFlowSession] 使用的規則整合，一律是執行環境已完成登記並凍結的 registry。
 *
 * @property moduleRegistry 規則模組。
 * @property componentRegistry 與正式對局相同的組件登記與生命週期。
 * @property aiStrategyRegistry AI 策略。
 * @property winCelebrationCueResolverRegistry 胡牌演出提示。
 * @property postActionExhaustiveDrawResolverRegistry 動作後的途中流局判定。
 * @property postReactionRoundOutcomeResolverRegistry 回應結束後的本局結果判定。
 * @property winRoundContinuationResolverRegistry 胡牌後本局是否繼續。
 * @property winSettlementDetailResolverRegistry 胡牌詳情。
 * @property gameCommandRegistry 擴充命令 handler。
 * @property gameActionCommandFactoryRegistry 把擴充動作轉成擴充命令的方式。
 * @property ruleDecisionResolverRegistry 規則選擇流程，例如補花。
 */
data class HeadlessFlowRegistries(
    val moduleRegistry: MahjongModuleRegistry,
    val componentRegistry: ComponentRegistry,
    val aiStrategyRegistry: MahjongAiStrategyRegistry,
    val winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry,
    val postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    val postReactionRoundOutcomeResolverRegistry: PostReactionRoundOutcomeResolverRegistry,
    val winRoundContinuationResolverRegistry: WinRoundContinuationResolverRegistry,
    val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
    val gameCommandRegistry: ExtensionGameCommandExecutorRegistry,
    val gameActionCommandFactoryRegistry: ExtensionGameActionCommandFactoryRegistry,
    val ruleDecisionResolverRegistry: RuleDecisionResolverRegistry,
)
