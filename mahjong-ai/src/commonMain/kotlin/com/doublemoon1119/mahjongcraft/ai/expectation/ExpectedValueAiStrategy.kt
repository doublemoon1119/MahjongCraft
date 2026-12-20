package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.ExpectationParameters
import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission

/**
 * 以期望值選擇行動的 AI 策略。
 *
 * - 規則事實來自規則模組的向聽計算與規則查詢，對各玩家的估計來自依規則登記的對手模型。策略本身不含任何特定規則的判斷。
 * - [level] 決定可使用的資訊，[parameters] 決定估計時使用的數值。
 * - 輸入相同，且注入的對手模型與擴充動作 handler 都是確定性的時，同一局面會得到相同決策。
 * - 每次決策都建立新的 [ExpectedValueEvaluator]，估計用的快取只存在於該次決策。
 * - 並行呼叫同一策略時，[services] 提供的對手模型與擴充動作轉換方式都必須支援並行使用。
 * - 規則選擇步驟（例如四川麻將的換三張）使用規則登記的選擇方式，見 [AiStrategyServices.ruleDecision]。
 * - 第三方擴充可以用其他 [level] 與 [parameters] 登記自己的策略，例如以 [InformationLevel.ADVANCED] 為基礎、更重視防守的版本。
 *
 * @property level 可使用的資訊範圍。
 * @property services 平台提供的規則模組、對手模型與擴充動作轉換。
 * @property parameters 估計參數。
 */
class ExpectedValueAiStrategy(
    val level: InformationLevel,
    private val services: AiStrategyServices,
    val parameters: ExpectationParameters = ExpectationParameters.DEFAULT,
) : MahjongAiStrategy {
    override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
        val module = services.ruleModule(context.snapshot)
        return ExpectedValueEvaluator(
            level = level,
            parameters = parameters,
            module = module,
            opponentModel = services.opponentModel(module, level.readingDepth),
            context = context,
        ).decide(services)
    }

    override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission = services.ruleDecision(context)
}
