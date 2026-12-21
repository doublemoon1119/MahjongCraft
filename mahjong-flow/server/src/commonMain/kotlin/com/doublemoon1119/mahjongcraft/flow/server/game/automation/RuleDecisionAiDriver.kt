package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.accepts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.outsideRule
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AutomatedRuleDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionCapture
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 解析 AI 與逾時真人的下一次規則選擇提交。
 *
 * 分成三步，都不讀寫權威狀態：
 * - [nextParticipant]：依呼叫端讀到的 [Game] 選出提交者，不建立規則模組，也不呼叫規則回呼。
 * - [capture]：依同一份 [Game] 備齊資料。逾時真人直接得到已驗證的預設提交；AI 得到問策略的請求。
 * - [decide]：只用 [RuleDecisionCapture.Pending] 內的資料經 [decisionExecutor] 問策略，再依同一份桌況驗證。沒有在等待上限內得到結果、
 *   策略丟出可隔離的例外，或結果不被接受時，使用擷取時的預設提交。
 *
 * 規則模組、解析器與策略都從正式啟動後已凍結的登記中心解析，因此計算期間不受登記變動影響。
 *
 * @property moduleRegistry 依對局設定取得規則模組。
 * @property resolverRegistry 各規則的規則選擇解析器。
 * @property aiStrategyRegistry 依策略 key 取得 AI 策略。
 * @property visibilityPolicy 建立 AI 視角的快照。
 * @property decisionExecutor 在 AI 專用的調度器上呼叫策略。
 */
class RuleDecisionAiDriver(
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val aiStrategyRegistry: MahjongAiStrategyRegistry,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val decisionExecutor: AiDecisionExecutor,
) {
    /**
     * 依 [game] 依玩家順序選出第一位尚未提交的 AI 或強制自動操作中的真人。只讀規則選擇與玩家資料，不建立規則模組，也不呼叫規則回呼。
     *
     * @param game 呼叫端讀到的權威遊戲。
     * @return 選出的參與者。沒有規則選擇，或沒有需要自動提交的參與者時為 null。
     */
    fun nextParticipant(game: Game): Uuid? {
        val ruleDecision = game.pendingRuleDecision ?: return null
        val pendingIds = ruleDecision.participantPlayerIds - ruleDecision.completedPlayerIds
        return game.tableState.players.firstOrNull { player ->
            player.id in pendingIds && (game.isAi(player.id) || player.id in game.forcedAutoPlayPlayerIds)
        }?.id
    }

    /**
     * 為 [nextParticipant] 選出的 [playerId] 備齊提交需要的資料。
     *
     * @param game 選出參與者時讀到的權威遊戲，也是提交內容的依據。
     * @param playerId [nextParticipant] 依 [game] 選出的參與者。
     * @return 真人的已驗證預設提交，或 AI 的策略請求。規則沒有解析器時為 null，規則選擇維持等待。
     * @throws RuleContractViolationException 真人的預設提交不符合目前選擇步驟。
     */
    suspend fun capture(game: Game, playerId: Uuid): RuleDecisionCapture? {
        val ruleDecision = checkNotNull(game.pendingRuleDecision) { "No rule decision is pending" }
        val module = moduleRegistry.getModule(game.tableState.config)
        val resolver = resolverRegistry.find(module.id) ?: return null
        val player = game.tableState.players.first { it.id == playerId }
        val input = ruleDecision.inputSpecsByPlayerId.getValue(player.id)
        val fallback = resolver.fallbackSubmission(game.tableState, ruleDecision, player.id, module)
        val request = RuleDecisionRequest(
            playerId = player.id,
            basis = game,
            ruleDecision = ruleDecision,
            module = module,
            resolver = resolver,
            input = input,
            fallback = fallback,
        )
        if (!game.isAi(player.id)) return RuleDecisionCapture.Ready(submit(request, fallback))
        val strategyKey = game.aiPlayerStrategyKeys[player.id]
        return RuleDecisionCapture.Pending(
            request = request,
            strategyKey = strategyKey,
            strategy = aiStrategyRegistry.resolve(strategyKey, module.id),
            context = RuleDecisionAiContext(
                snapshot = outsideRule { visibilityPolicy.snapshotFor(game, player.id) },
                selfId = player.id,
                timing = ruleDecision.timing,
                stepId = ruleDecision.stepId,
                inputSpec = input,
            ),
        )
    }

    /**
     * 依 [pending] 問策略並驗證結果。
     *
     * @param pending [capture] 產生的 AI 請求。
     * @return 要提交的命令。這一局已有策略呼叫正在計算時為 null。
     * @throws RuleContractViolationException 策略與預設提交都不符合目前選擇步驟。
     */
    suspend fun decide(pending: RuleDecisionCapture.Pending): AutomatedRuleDecision? {
        val request = pending.request
        val submission = decisionExecutor.decide(
            gameId = request.basis.id,
            matchId = request.basis.matchId,
            playerId = request.playerId,
            strategyKey = pending.strategyKey,
            decide = { pending.strategy.decideRuleDecision(pending.context) },
            fallback = { request.fallback },
        ) ?: return null
        return submit(request, submission)
    }

    /**
     * 驗證 [submission]，不被接受時改用預設提交，再組成提交命令。
     *
     * @param request 提交所屬的請求。
     * @param submission 要驗證的提交。
     * @return 提交命令。
     * @throws RuleContractViolationException [submission] 與預設提交都不被接受。
     */
    private fun submit(request: RuleDecisionRequest, submission: RuleDecisionSubmission): AutomatedRuleDecision {
        val validated = submission.takeIf { request.accepts(it) } ?: request.fallback
        if (!request.accepts(validated)) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                diagnostic = "Rule decision ${request.ruleDecision.stepId} has no valid automatic submission for ${request.playerId}",
            )
        }
        return AutomatedRuleDecision(
            playerId = request.playerId,
            command = GameCommand.SubmitRuleDecision(request.ruleDecision.id, validated),
            clearsForcedAutoPlay = request.playerId in request.basis.forcedAutoPlayPlayerIds,
            basis = request.basis,
        )
    }

    /**
     * [submission] 是否符合輸入規格與規則的驗證。
     *
     * @param submission 要驗證的提交。
     * @return 被接受時為 true。
     */
    private fun RuleDecisionRequest.accepts(submission: RuleDecisionSubmission): Boolean = input.accepts(submission) && resolver.accepts(basis.tableState, ruleDecision, playerId, submission, module)
}
