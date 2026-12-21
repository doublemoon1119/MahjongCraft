package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.contractCall
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionWindows
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 在一筆寫入中排定本局收尾的下一步，並開啟該時間點的規則選擇。規則不需要選擇時同樣排定。
 *
 * 只處理 [Step.isCurrent] 認可、仍掛著 [Step.expects] 接受的待完成流程且沒有開著選擇視窗的對局；[Step.requiresRoundInProgress] 的步驟
 * 另外要求本局尚未結束。其餘情況不改變對局。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property moduleRegistry 依桌況設定取得規則模組。
 * @property resolverRegistry 取得規則提供的選擇流程解析器。
 * @property abortGameHandler 規則契約無法安全繼續時，以交易讀到的對局版本為條件中止它。
 * @property failurePolicy 判斷開窗時規則丟出的失敗能否當成違反契約處理。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class ScheduleRoundConclusionStepUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val failurePolicy: ExtensionFailurePolicy,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 排定 [step] 並開啟對應的規則選擇。
     *
     * 開窗時規則違反契約（包括丟出可隔離的失敗）：不寫入，只在權威對局的版本仍是交易讀到的版本時中止這一場，只處理一次。取消與不可隔離的錯誤原樣傳出。
     *
     * @param gameId 要排定的對局。
     * @param step 要排定的步驟，也決定哪些對局仍是同一個局面。
     * @return 這次排定的結果。
     */
    suspend operator fun invoke(gameId: Uuid, step: Step): Result {
        val ruleFailures = RuleFailureLedger.open()
        val result = try {
            ruleFailures.track {
                gameRepository.updateGameConcluding(
                    gameId = gameId,
                    history = { _, _, update -> update.historyDrafts },
                    source = step.source,
                ) { game ->
                    val applicable = game != null &&
                        step.isCurrent(game, gameRepository.loadGeneration()) &&
                        step.expects(game.pendingTransition) &&
                        game.pendingRuleDecision == null &&
                        (!step.requiresRoundInProgress || game.tableState.turnPhase !is TurnPhase.RoundOver)
                    if (!applicable) return@updateGameConcluding game to Update(Result.NotApplicable, emptyList())
                    val scheduled = game.copy(pendingTransition = step.scheduled)
                    val opened = failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Opening the ${step.timing} rule decision failed" }) {
                        RuleDecisionWindows.open(scheduled, step.timing, moduleRegistry.getModule(game.tableState.config), resolverRegistry, ids)
                    }
                    // 排定一定改變待完成流程，這筆寫入提交後的決策修訂是下一個。
                    val outcome = if (opened.game.pendingRuleDecision != null) Result.Opened else Result.Scheduled(opened.game.copy(decisionRevision = game.nextDecisionRevision()))
                    opened.game to Update(outcome, opened.historyDrafts)
                }.result
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, gameId) ?: throw violation
            return if (abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)) Result.Aborted(violation.reasonId) else Result.NotApplicable
        }
        return result.outcome
    }

    /**
     * 本局收尾中由這個用例排定的步驟。
     *
     * @property scheduled 排定的待完成流程。
     * @property timing 同一筆寫入中開啟規則選擇的時間點。
     * @property requiresRoundInProgress 本局必須尚未結束才能排定。
     * @property source 排定的寫入來源，見 [RoundConclusionWriteSource]。
     */
    sealed interface Step {
        val scheduled: PendingGameTransition
        val timing: RuleDecisionTiming
        val requiresRoundInProgress: Boolean
        val source: RoundConclusionWriteSource

        /**
         * 判斷 [game] 是否仍是決定進行這一步時的同一個局面。
         *
         * @param game 交易讀到的對局。
         * @param loadGeneration 交易讀到的狀態所屬的載入代數。
         * @return 仍是同一個局面時為 true。
         */
        fun isCurrent(game: Game, loadGeneration: Long): Boolean

        /**
         * 判斷對局目前掛著的待完成流程是否就是這一步要接手的。
         *
         * @param pending 對局目前掛著的待完成流程。沒有時為 null。
         * @return 可以排定這一步時為 true。
         */
        fun expects(pending: PendingGameTransition?): Boolean

        /**
         * 牌山已摸完、反應後的特殊結果不成立時，把 [exhaustedWall] 換成一般流局結算，先開啟結算前的規則選擇。
         * 沒有開啟選擇時呼叫端接著結算。要求同一次載入的對局仍掛著同一次牌山已摸完，而且本局尚無結算摘要。
         *
         * @property exhaustedWall 要接手的 [PendingGameTransition.ResolveExhaustedWall]。
         */
        data class ExhaustiveDrawSettlement(val exhaustedWall: RoundConclusionCredential) : Step {
            override val scheduled: PendingGameTransition = PendingGameTransition.SettleExhaustiveDraw
            override val timing: RuleDecisionTiming = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW
            override val requiresRoundInProgress: Boolean = true
            override val source: RoundConclusionWriteSource = RoundConclusionWriteSource.EXHAUSTED_WALL_SCHEDULE

            override fun isCurrent(game: Game, loadGeneration: Long): Boolean = exhaustedWall.isHeldBy(game, loadGeneration) && game.roundCompletion == null

            override fun expects(pending: PendingGameTransition?): Boolean = pending is PendingGameTransition.ResolveExhaustedWall && pending == exhaustedWall.transition
        }

        /**
         * 本局已結算時排定換局，先開啟本局結算後的規則選擇。換局等呈現結束後才進行。要求與 [round] 同一局，且目前掛著的
         * 正是 [transition]。
         *
         * @property round 讀到 [transition] 時的對局，只用它的場地、場次、局序與開局世代辨認同一局。
         * @property transition 這一步要接手的本局結算後待完成流程。
         * @property loadGeneration 讀到或採用 [transition] 時權威狀態的載入代數。排定的交易讀到另一次載入時不排定，讀檔後重現的相同待完成流程也被拒。
         */
        data class RoundChange(
            val round: Game,
            val transition: PendingGameTransition.BeginRoundEndDecision,
            val loadGeneration: Long,
        ) : Step {
            override val scheduled: PendingGameTransition = PendingGameTransition.AdvanceRound
            override val timing: RuleDecisionTiming = RuleDecisionTiming.ROUND_END
            override val requiresRoundInProgress: Boolean = false
            override val source: RoundConclusionWriteSource = RoundConclusionWriteSource.REGULAR

            override fun isCurrent(game: Game, loadGeneration: Long): Boolean = loadGeneration == this.loadGeneration && game.isSameRoundAs(round)

            override fun expects(pending: PendingGameTransition?): Boolean = pending == transition
        }
    }

    /** 排定的結果。 */
    sealed interface Result {
        /** 排定了步驟，並開啟了規則選擇。步驟在選擇關閉後才接續。 */
        data object Opened : Result

        /**
         * 規則不需要選擇，直接排定了步驟。
         *
         * @property game 這筆寫入提交的對局，決策修訂是提交後的值。
         */
        data class Scheduled(val game: Game) : Result

        /**
         * 沒有改變對局，例如：
         *
         * - 對局已不存在，或已換局、換場，或已不是步驟認可的局面。
         * - 沒有掛著預期的待完成流程，或仍有選擇視窗開著。
         * - 步驟要求本局尚未結束，但本局已以其他方式結束。
         * - 開窗時規則違反契約，但這一場在讀到之後已改變或已結束，沒有中止。對局沒有寫入，之後的摸牌或接續
         *   依當時的對局重新判斷。
         */
        data object NotApplicable : Result

        /**
         * 開窗時規則違反契約，已中止這一場。
         *
         * @property reasonId 中止原因識別碼。
         */
        data class Aborted(val reasonId: String) : Result
    }

    /**
     * 原子更新的結果與歷史事實。
     *
     * @property outcome 回傳給呼叫端的結果。
     * @property historyDrafts 開啟視窗時要記錄的事實。
     */
    private data class Update(val outcome: Result, val historyDrafts: List<HistoryEventDraft>)
}
