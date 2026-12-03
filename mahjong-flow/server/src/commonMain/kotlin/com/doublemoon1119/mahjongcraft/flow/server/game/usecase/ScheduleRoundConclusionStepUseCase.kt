package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 在一筆寫入中排定本局收尾的下一步，並開啟該時間點的規則選擇。規則不需要選擇時同樣排定。
 *
 * 只處理與讀到時同一局、仍掛著 [Step.expects] 接受的待完成流程且沒有開著選擇視窗的對局；[Step.requiresRoundInProgress] 的步驟另外要求
 * 本局尚未結束。其餘情況不改變對局。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property moduleRegistry 依桌況設定取得規則模組。
 * @property resolverRegistry 取得規則提供的選擇流程解析器。
 * @property snapshotSynchronizer 開啟規則選擇後更新觀看者快照。只排定時不同步，由之後執行排定步驟的寫入同步。
 * @property abortGameHandler 規則契約無法安全繼續時，以交易讀到的對局為基準中止它。
 */
class ScheduleRoundConclusionStepUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val abortGameHandler: GameAbortHandler,
) {
    /**
     * 排定 [step] 並開啟對應的規則選擇。
     *
     * 開窗時規則違反契約：不寫入，以交易讀到的對局中止這一場，只處理一次。
     *
     * @param round 決定進行這一步時讀到的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @param step 要排定的步驟。
     * @return 這次排定的結果。
     */
    suspend operator fun invoke(round: Game, step: Step): Result {
        var basis: Game? = null
        val result = try {
            gameRepository.updateGame(
                gameId = round.id,
                history = { _, _, update -> update.historyDrafts },
            ) { game ->
                val applicable = game != null &&
                    game.isSameRoundAs(round) &&
                    step.expects(game.pendingTransition) &&
                    game.pendingRuleDecision == null &&
                    (!step.requiresRoundInProgress || game.tableState.turnPhase !is TurnPhase.RoundOver)
                if (!applicable) return@updateGame game to Update(Result.NotApplicable, emptyList())
                basis = game
                val scheduled = game.copy(pendingTransition = step.scheduled)
                val opened = RuleDecisionWindows.open(scheduled, step.timing, moduleRegistry.getModule(game.tableState.config), resolverRegistry)
                val outcome = if (opened.game.pendingRuleDecision != null) Result.Opened else Result.Scheduled
                opened.game to Update(outcome, opened.historyDrafts)
            }
        } catch (violation: RuleContractViolationException) {
            val readGame = checkNotNull(basis) { "A rule decision is opened only after reading the game" }
            return if (abortGameHandler.abortAfterFailure(readGame, violation.reasonId, violation)) Result.Aborted(violation.reasonId) else Result.NotApplicable
        }
        if (result.outcome == Result.Opened) snapshotSynchronizer.syncAll(round.id)
        return result.outcome
    }

    /**
     * 本局收尾中由這個用例排定的步驟。
     *
     * @property scheduled 排定的待完成流程。
     * @property timing 同一筆寫入中開啟規則選擇的時間點。
     * @property requiresRoundInProgress 本局必須尚未結束才能排定。
     */
    sealed interface Step {
        val scheduled: PendingGameTransition
        val timing: RuleDecisionTiming
        val requiresRoundInProgress: Boolean

        /**
         * 判斷對局目前掛著的待完成流程是否就是這一步要接手的。
         *
         * @param pending 對局目前掛著的待完成流程。沒有時為 null。
         * @return 可以排定這一步時為 true。
         */
        fun expects(pending: PendingGameTransition?): Boolean

        /**
         * 牌山摸盡、本局沒有以其他方式結束時排定一般流局結算，先開啟結算前的規則選擇。
         * 沒有開啟選擇時呼叫端接著結算。要求目前沒有待完成流程。
         */
        data object ExhaustiveDrawSettlement : Step {
            override val scheduled: PendingGameTransition = PendingGameTransition.SettleExhaustiveDraw
            override val timing: RuleDecisionTiming = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW
            override val requiresRoundInProgress: Boolean = true

            override fun expects(pending: PendingGameTransition?): Boolean = pending == null
        }

        /**
         * 本局已結算時排定換局，先開啟本局結算後的規則選擇。換局等呈現結束後才進行。要求目前掛著的正是 [transition]。
         *
         * @property transition 這一步要接手的本局結算後待完成流程。
         */
        data class RoundChange(val transition: PendingGameTransition.BeginRoundEndDecision) : Step {
            override val scheduled: PendingGameTransition = PendingGameTransition.AdvanceRound
            override val timing: RuleDecisionTiming = RuleDecisionTiming.ROUND_END
            override val requiresRoundInProgress: Boolean = false

            override fun expects(pending: PendingGameTransition?): Boolean = pending == transition
        }
    }

    /** 排定的結果。 */
    sealed interface Result {
        /** 排定了步驟，並開啟了規則選擇。步驟在選擇關閉後才接續。 */
        data object Opened : Result

        /** 規則不需要選擇，直接排定了步驟。 */
        data object Scheduled : Result

        /**
         * 沒有改變對局，例如：
         *
         * - 對局已不存在，或已換局、換場。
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
