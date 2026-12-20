package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionCommandCandidate
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot

/**
 * 以登記表提供 [AiStrategyServices]。登記表凍結後才供決策使用，所以可跨執行緒呼叫。
 *
 * @property moduleRegistry 依對局設定取得規則模組。
 * @property extensionActionRegistry 將規則擴充動作轉成命令候選。
 * @property opponentModelRegistry 依規則建立對手模型。
 * @property ruleDecisionAiRegistry 依規則決定規則選擇步驟的提交。
 */
class RegisteredAiStrategyServices(
    private val moduleRegistry: MahjongModuleRegistry,
    private val extensionActionRegistry: ExtensionGameActionAiRegistry,
    private val opponentModelRegistry: OpponentModelRegistry,
    private val ruleDecisionAiRegistry: RuleDecisionAiRegistry,
) : AiStrategyServices {
    override fun ruleModule(snapshot: TableStateSnapshot): MahjongRuleModule<*> = moduleRegistry.getModule(snapshot.config)

    override fun extensionCommandCandidates(action: ExtensionGameAction, context: AiDecisionContext): List<ExtensionCommandCandidate> = extensionActionRegistry.createCandidates(action, context)

    override fun opponentModel(module: MahjongRuleModule<*>, depth: ReadingDepth): OpponentModel = opponentModelRegistry.create(module, depth)

    override fun ruleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission = ruleDecisionAiRegistry.decide(context, moduleRegistry.getModule(context.snapshot.config))
}
