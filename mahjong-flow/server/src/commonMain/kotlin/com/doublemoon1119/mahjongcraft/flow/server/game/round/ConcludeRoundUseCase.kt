package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.concludedDrawOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.applyTo
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleComponentChecker
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionWindows
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.game.step.wonTileMove
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 在一筆寫入中接手 [PendingGameTransition.ConcludeRound]：補上本局的結算摘要，或判定和牌後本局繼續。
 *
 * 只處理與讀到時同一局、仍掛著同一個 [PendingGameTransition.ConcludeRound]、本局仍已結束且沒有開著選擇視窗的對局；
 * 其餘情況不改變對局，回傳 [Result.Stale]。
 *
 * - 流局：依本局結束方式寫入結算摘要，換成 [PendingGameTransition.BeginRoundEndDecision]。
 * - 和牌：以保存的 [ConcludedWinBasis] 與結束前後的桌況詢問 [resolution]，同筆清除 [Game.ruleDecisionWin] 並記錄判定。
 *   - [WinRoundDirective.EndRound]：寫入結算摘要，換成 [PendingGameTransition.BeginRoundEndDecision]。
 *   - [WinRoundDirective.ContinueRound]：和牌張仍在宣告者手上時（搶槓或搶移出手牌的擴充動作），先移到宣告者的牌河，
 *     與捨牌被和的牌相同。套用後續桌況、換成 [PendingGameTransition.AwaitContinuationPresentation]，並嘗試
 *     開啟 [RuleDecisionTiming.WIN_CONTINUES] 的規則選擇。規則指定了和牌張的牌區時，同時記下要移到贏家面前的牌；
 *     這筆寫入不移動它，移牌與移除等待見 [PendingGameTransition.AwaitContinuationPresentation]。
 * - 新的待完成流程實例編號取這筆寫入提交後的決策修訂。目前協程情境有登記範圍時，由範圍登記這筆寫入掛上的待完成流程。
 * - 規則違反契約：不寫入，只在權威對局的版本仍是交易讀到的版本時中止這一場，只處理一次。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property moduleRegistry 依桌況設定取得規則模組。
 * @property resolution 和牌後本局要不要繼續的判定。
 * @property ruleDecisionResolverRegistry 取得規則提供的選擇流程。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌。
 * @property componentRegistry 正式組件定義。
 * @property abortGameHandler 規則契約無法安全繼續時，以交易讀到的對局版本為條件中止它。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class ConcludeRoundUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolution: WinRoundContinuationResolution,
    private val ruleDecisionResolverRegistry: RuleDecisionResolverRegistry,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val componentRegistry: ComponentRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 接手 [transition]。
     *
     * 補上摘要或判定續局的寫入被採用時，以採用後的對局與結果向 [presentation] 取得排入呈現的動作，在交易鎖釋放後、這個用例返回之前執行；
     * 呼叫端在寫入之後被取消也照常排入。
     *
     * @param round 讀到 [transition] 時的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @param transition 要接手的待完成流程。
     * @param loadGeneration 讀到 [round] 時權威狀態的載入代數。交易讀到的狀態已是另一次載入時不處理，讀檔後重現的相同局面也被拒。
     * @param presentation 依採用後的對局與 [Result.Ended] 或 [Result.Continued] 建立排入呈現的動作。必須同步、只建立動作，
     *   不讀權威狀態、不呼叫規則模組。不排入時回傳 null。
     * @return 這次接手的結果。
     */
    suspend operator fun invoke(
        round: Game,
        transition: PendingGameTransition.ConcludeRound,
        loadGeneration: Long,
        presentation: (adopted: Game, result: Result) -> (() -> Unit)? = { _, _ -> null },
    ): Result {
        val ruleFailures = RuleFailureLedger.open()
        val update = try {
            ruleFailures.track {
                gameRepository.updateGameConcluding(
                    gameId = round.id,
                    history = { _, _, update -> update.historyDrafts },
                    afterReleased = { adopted, update ->
                        val outcome = update.outcome
                        if (adopted != null && (outcome is Result.Ended || outcome is Result.Continued)) presentation(adopted, outcome) else null
                    },
                ) { game ->
                    val applicable = game != null &&
                        gameRepository.loadGeneration() == loadGeneration &&
                        game.isSameRoundAs(round) &&
                        game.pendingTransition == transition &&
                        game.pendingRuleDecision == null &&
                        game.tableState.turnPhase is TurnPhase.RoundOver
                    if (!applicable) return@updateGameConcluding game to Update(Result.Stale, emptyList())
                    conclude(game, transition)
                }.result
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, round.id) ?: throw violation
            return if (abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)) Result.Aborted(violation.reasonId) else Result.Stale
        }
        return update.outcome
    }

    /**
     * 依本局結束方式產生這筆寫入的對局與結果。
     *
     * @param game 交易讀到、仍掛著 [transition] 的對局。
     * @param transition 要接手的待完成流程。
     * @return 寫入後的對局與結果。
     * @throws RuleContractViolationException 結束方式與保存的和牌依據不符、規則給的換局指示不成立、規則讓本局繼續的判定無法套用，
     *   或開窗違反契約時。
     */
    private fun conclude(
        game: Game,
        transition: PendingGameTransition.ConcludeRound,
    ): Pair<Game, Update> {
        val module = moduleRegistry.getModule(game.tableState.config)
        val conclusion = (game.tableState.turnPhase as TurnPhase.RoundOver).conclusion
        val winBasis = transition.winBasis
        if (conclusion !is RoundConclusion.Win) {
            if (winBasis != null) contractViolation("A drawn round must not carry a win basis")
            val roundEnd = roundEnd(game)
            val summary = drawCompletion(game, module)
            val ended = game.copy(roundCompletion = summary, pendingTransition = roundEnd, concludedWinSettlement = null)
            return ended to Update(Result.Ended(ended, roundEnd), RoundAccountingRecording.totalHistoryDrafts(summary))
        }
        if (winBasis == null || winBasis.winnerPlayerIds != conclusion.winnerPlayerIds) {
            contractViolation("A concluded win must carry a win basis with the same winners")
        }
        val continuation = resolution.resolve(
            context = WinRoundContinuationContext(
                previousTableState = transition.previousTableState,
                settledTableState = game.tableState,
                winnerPlayerIds = winBasis.winnerPlayerIds,
                ronDiscarderId = winBasis.reactionSourcePlayerId,
                winningTileId = winBasis.winningTileId,
            ),
            ruleModule = module,
        )
        val directive = continuation.directive
        val resolved = HistoryEventDraft(
            actorPlayerId = null,
            fact = HistoryFact.WinContinuationResolved(
                directive = directive,
                revealsWinnerHands = game.ruleDecisionWin?.revealsWinnerHands ?: (directive as? WinRoundDirective.ContinueRound)?.revealsWinnerHands ?: true,
            ),
        )
        return when (directive) {
            WinRoundDirective.EndRound -> {
                val roundEnd = roundEnd(game)
                val summary = winCompletion(game, winBasis, module)
                val ended = game.copy(
                    roundCompletion = summary,
                    pendingTransition = roundEnd,
                    ruleDecisionWin = null,
                    concludedWinSettlement = null,
                )
                ended to Update(Result.Ended(ended, roundEnd), listOf(resolved) + RoundAccountingRecording.totalHistoryDrafts(summary))
            }

            is WinRoundDirective.ContinueRound -> {
                val settledState = discardClaimedTile(game.tableState, winBasis, module)
                val continuedState = try {
                    directive.applyTo(settledState, winBasis.winnerPlayerIds)
                } catch (invalid: IllegalArgumentException) {
                    throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, "Invalid win continuation: ${invalid.message}", invalid)
                }
                // 下一位摸不到牌時本局接著以牌牆摸完結束，這次胡牌的結算整個留到本局結束時一起呈現。
                val wallExhausted = continuedState.tileWall.draw().tile == null
                val keepsSettlement = wallExhausted || directive.settlementDetail == ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END
                // 本局結束時已不需要替繼續打的贏家保密，留到那時的結算列出胡牌當下的手牌；只有規則選擇不攤牌的和牌照舊。
                val deferred = game.concludedWinSettlement?.takeIf { keepsSettlement }?.shownAs(
                    revealsWinnerHands = game.ruleDecisionWin?.revealsWinnerHands ?: true,
                    includesWinnerDetails = directive.settlementDetail != ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
                )
                val continued = game.copy(
                    tableState = continuedState,
                    pendingTransition = null,
                    ruleDecisionWin = null,
                    deferredWinSettlements = game.deferredWinSettlements + listOfNotNull(deferred),
                    roundAccounting = game.concludedWinSettlement?.let { settlement ->
                        RoundAccountingRecording.withContinuingWin(game, settlement, keptForRoundEnd = keepsSettlement, reasonIds = module.settlementPaymentReasonIds)
                    } ?: game.roundAccounting,
                    concludedWinSettlement = null,
                )
                val opened = RuleDecisionWindows.open(continued, RuleDecisionTiming.WIN_CONTINUES, module, ruleDecisionResolverRegistry, ids)
                val wait = PendingGameTransition.AwaitContinuationPresentation(
                    instance = game.nextDecisionRevision(),
                    wonTile = continuation.wonTileAreaId?.let { areaId -> continuedState.wonTileMove(winBasis.winningTileId, winBasis.winnerPlayerIds, areaId) },
                )
                val waiting = opened.game.copy(pendingTransition = wait)
                waiting to Update(Result.Continued(waiting, directive, wait, wallExhausted), listOf(resolved) + opened.historyDrafts)
            }
        }
    }

    /**
     * 把仍在反應來源手上的和牌張移到他的牌河，並接在本局的打牌順序之後。
     *
     * 搶槓或搶移出手牌的擴充動作時，那次宣告視為沒發生，被和的牌留在宣告者手上。本局繼續前要離開手牌，宣告者才會回到
     * 等待摸牌時的張數。這不是一次捨牌，不記入宣告者的動作紀錄。
     *
     * @param state 和牌結算後的桌況。
     * @param winBasis 保存的和牌依據。
     * @param module 對局採用的規則模組。
     * @return 移牌後的桌況。自摸，或和牌張不在反應來源手上時維持原樣。
     */
    private fun discardClaimedTile(state: TableState, winBasis: ConcludedWinBasis, module: MahjongRuleModule<*>): TableState {
        val source = state.players.firstOrNull { it.id == winBasis.reactionSourcePlayerId } ?: return state
        val removed = source.hand.discardById(winBasis.winningTileId) ?: return state
        val hand = if (handSortPreferenceStore.isEnabled(source.id)) removed.hand.organize(module.tileOrder) else removed.hand
        val updated = source.copy(hand = hand, discardPile = source.discardPile.discardTile(removed.tile))
        return RuleComponentChecker(componentRegistry, module.id).initializeCreatedRecords(
            before = state,
            after = state.copy(
                players = state.players.map { if (it.id == source.id) updated else it },
                discardOrder = state.discardOrder + removed.tile.id,
            ),
            source = "ClaimedDeclarationTile",
        )
    }

    /**
     * 本局結算後的待完成流程，實例編號取這筆寫入提交後的決策修訂。
     *
     * @param game 交易讀到的對局。
     * @return 新的待完成流程。
     */
    private fun roundEnd(game: Game): PendingGameTransition.BeginRoundEndDecision = PendingGameTransition.BeginRoundEndDecision(instance = game.nextDecisionRevision())

    /**
     * 依流局結束方式建立結算摘要。
     *
     * @param game 以流局結束本局的對局。
     * @param module 對局採用的規則模組。
     * @return 結算摘要。
     */
    private fun drawCompletion(game: Game, module: MahjongRuleModule<*>): RoundCompletionSummary {
        val state = game.tableState
        val outcome = state.concludedDrawOutcome() ?: contractViolation("The round did not conclude with a draw")
        val directive = module.resolveRoundTransition(
            context = RoundTransitionContext(
                tableState = state,
                outcomeId = outcome.outcomeId,
                classification = outcome.classification,
                beneficiaryPlayerIds = outcome.beneficiaryPlayerIds,
                responsiblePlayerIds = outcome.responsiblePlayerIds,
                exhaustiveDrawReason = outcome.reason,
            ),
        )
        return summary {
            RoundCompletionSummary(
                outcomeId = outcome.outcomeId,
                classification = outcome.classification,
                beneficiaryPlayerIds = outcome.beneficiaryPlayerIds,
                responsiblePlayerIds = outcome.responsiblePlayerIds,
                transitionDirective = directive,
                settledScoresByPlayerId = state.players.associate { it.id to it.score },
                nextComboCountOverride = null,
                roundTotal = RoundAccountingRecording.totalAfterRoundEnd(game, emptyMap(), module.settlementPaymentReasonIds),
            )
        }
    }

    /**
     * 依保存的和牌依據建立結算摘要。
     *
     * @param game 以和牌結束本局的對局。
     * @param winBasis 結束本局時保存的和牌依據。
     * @param module 對局採用的規則模組。
     * @return 結算摘要。
     */
    private fun winCompletion(game: Game, winBasis: ConcludedWinBasis, module: MahjongRuleModule<*>): RoundCompletionSummary {
        val state = game.tableState
        val directive = module.resolveRoundTransition(
            context = RoundTransitionContext(
                tableState = state,
                outcomeId = winBasis.outcomeId,
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = winBasis.winnerPlayerIds,
                responsiblePlayerIds = winBasis.responsiblePlayerIds,
            ),
        )
        return summary {
            RoundCompletionSummary(
                outcomeId = winBasis.outcomeId,
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = winBasis.winnerPlayerIds,
                responsiblePlayerIds = winBasis.responsiblePlayerIds,
                transitionDirective = directive,
                settledScoresByPlayerId = state.players.associate { it.id to it.score },
                nextComboCountOverride = null,
                roundTotal = game.concludedWinSettlement
                    ?.let { settlement -> RoundAccountingRecording.totalAfterWin(game, settlement, module.settlementPaymentReasonIds) }
                    ?: RoundAccountingRecording.totalAfterRoundEnd(game, emptyMap(), module.settlementPaymentReasonIds),
            )
        }
    }

    /**
     * 建立結算摘要。規則給的換局指示不成立時（例如下一任莊家不在本桌），摘要的驗證失敗視為規則違反契約。
     *
     * @param build 建立摘要。
     * @return 結算摘要。
     * @throws RuleContractViolationException 摘要驗證失敗時。
     */
    private inline fun summary(build: () -> RoundCompletionSummary): RoundCompletionSummary = try {
        build()
    } catch (invalid: IllegalArgumentException) {
        throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, "Invalid round completion: ${invalid.message}", invalid)
    }

    /**
     * 回報本局結束資料與規則契約不符。
     *
     * @param diagnostic 診斷訊息。
     * @throws RuleContractViolationException 一律丟出。
     */
    private fun contractViolation(diagnostic: String): Nothing = throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, diagnostic)

    /** 接手的結果。 */
    sealed interface Result {
        /**
         * 寫入了本局的結算摘要，換成本局結算後的待完成流程。
         *
         * @property game 寫入的對局。決策修訂尚未指定，以 [roundEnd] 的實例編號為準。
         * @property roundEnd 新掛上的待完成流程。
         */
        data class Ended(val game: Game, val roundEnd: PendingGameTransition.BeginRoundEndDecision) : Result

        /**
         * 和牌後本局繼續，換成等待續打的和牌呈現。
         *
         * @property game 寫入的對局。決策修訂尚未指定。
         * @property directive 規則的判定。
         * @property wait 新掛上的待完成流程。
         * @property wallExhausted 下一位已摸不到牌，本局接著以牌牆摸完結束。這次胡牌的結算已加進 [Game.deferredWinSettlements]，
         *   留到本局結束時呈現。
         */
        data class Continued(
            val game: Game,
            val directive: WinRoundDirective.ContinueRound,
            val wait: PendingGameTransition.AwaitContinuationPresentation,
            val wallExhausted: Boolean = false,
        ) : Result

        /**
         * 沒有改變對局。包括：
         *
         * - 對局已不再掛著這一次的待完成流程，例如另一個接手的工作已完成同一步，或已換局、換場、移除。
         * - 仍掛著同一個待完成流程，但已開著選擇視窗，或本局不是已結束的階段。
         * - 規則違反契約，但交易讀到的對局已被取代，沒有中止。
         */
        data object Stale : Result

        /**
         * 規則違反契約，已中止這一場。
         *
         * @property reasonId 中止原因識別碼。
         */
        data class Aborted(val reasonId: String) : Result
    }

    /**
     * 原子更新的結果與歷史事實。
     *
     * @property outcome 回傳給呼叫端的結果。
     * @property historyDrafts 這筆寫入要記錄的事實。
     */
    private data class Update(val outcome: Result, val historyDrafts: List<HistoryEventDraft>)
}
