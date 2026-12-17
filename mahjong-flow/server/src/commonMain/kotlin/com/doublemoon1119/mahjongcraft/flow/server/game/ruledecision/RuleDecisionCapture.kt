package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver

/** [RuleDecisionAiDriver.capture] 的結果。 */
sealed interface RuleDecisionCapture {
    /**
     * 不需要問策略的提交，例如逾時真人的預設提交，已依擷取的遊戲驗證。
     *
     * @property decision 要提交的命令。
     */
    data class Ready(val decision: AutomatedRuleDecision) : RuleDecisionCapture

    /**
     * 需要問 AI 策略的提交，交給 [RuleDecisionAiDriver.decide]。
     *
     * @property request 擷取的請求。
     * @property strategyKey AI 的策略 key，只用於回報。
     * @property strategy 擷取時解析出的策略。
     * @property context 交給策略的玩家視角情境。
     */
    data class Pending(
        val request: RuleDecisionRequest,
        val strategyKey: String?,
        val strategy: MahjongAiStrategy,
        val context: RuleDecisionAiContext,
    ) : RuleDecisionCapture
}
