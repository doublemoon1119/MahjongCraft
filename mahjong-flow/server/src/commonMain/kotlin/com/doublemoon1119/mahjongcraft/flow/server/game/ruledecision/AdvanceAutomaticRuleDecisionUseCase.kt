package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionPresentationUpdate
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 在呈現閒置後，收斂不需要玩家輸入的規則選擇步驟。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property moduleRegistry 依桌況設定取得規則模組。
 * @property resolverRegistry 取得規則提供的選擇流程解析器。
 * @property presentationPublisher 更新規則選擇結果改變的牌區與局況。
 * @property winPresentationStager 將規則選擇步驟直接成立的和牌交給共用胡牌演出與結算呈現。
 * @property handSortPreferenceStore 規則選擇過程中玩家整理手牌時，查詢是否依規則牌序整理。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class AdvanceAutomaticRuleDecisionUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val winPresentationStager: RuleDecisionWinPresentationStager,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 收斂目前連續的自動步驟。交易讀到的對局正在等待續打的和牌呈現（[PendingGameTransition.AwaitContinuationPresentation]）時不收斂。
     *
     * @param gameId 對局 Uuid。
     * @return 權威 rule decision 或桌況是否實際改變。
     */
    suspend operator fun invoke(gameId: Uuid): Boolean {
        val (update, credential) = gameRepository.updateGameConcluding(
            gameId = gameId,
            history = { _, _, result -> result.historyDrafts },
            afterReleased = { _, result ->
                result.presentationUpdate?.takeIf { result.changed }?.let { presentation -> { presentation.publish(presentationPublisher) } }
            },
        ) { game ->
            val currentGame = game
                ?: return@updateGameConcluding null to AutomaticRuleDecisionUpdate(emptyList())
            if (currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) {
                return@updateGameConcluding currentGame to AutomaticRuleDecisionUpdate(emptyList())
            }
            val ruleDecision = currentGame.pendingRuleDecision
                ?: return@updateGameConcluding currentGame to AutomaticRuleDecisionUpdate(emptyList())
            if (ruleDecision.participantPlayerIds.isNotEmpty()) {
                return@updateGameConcluding currentGame to AutomaticRuleDecisionUpdate(emptyList())
            }
            val module = moduleRegistry.getModule(currentGame.tableState.config)
            val resolver = resolverRegistry.find(module.id)
                ?: return@updateGameConcluding currentGame to AutomaticRuleDecisionUpdate(emptyList())
            var updated = currentGame
            val presentationSteps = mutableListOf<TableStep>()
            val wins = mutableListOf<Pair<RuleDecisionWin, WinSettlementPresentationRequest>>()
            val drafts = buildList {
                repeat(MAX_AUTOMATIC_RULE_DECISION_STEPS) {
                    val currentRuleDecision = updated.pendingRuleDecision
                        ?: return@repeat
                    if (currentRuleDecision.participantPlayerIds.isNotEmpty()) return@repeat
                    val resolution = resolver.resolve(updated.tableState, currentRuleDecision, module)
                    updated = RuleDecisionWindows.advance(updated, currentRuleDecision, resolution, module, resolverRegistry, handSortPreferenceStore::isEnabled, ids)
                    presentationSteps += RuleDecisionWindows.presentedSteps(resolution, module, handSortPreferenceStore::isEnabled) + TableStep(updated.tableState, emptyList())
                    add(
                        element = HistoryEventDraft(
                            actorPlayerId = null,
                            fact = HistoryFact.RuleDecisionAutomaticallyResolved(
                                timing = currentRuleDecision.timing,
                                stepId = currentRuleDecision.stepId,
                                stepIndex = currentRuleDecision.stepIndex,
                                nextStepId = resolution.nextStep?.stepId,
                            ),
                        ),
                    )
                    addAll(resolution.replacementHistoryDrafts(currentRuleDecision.timing))
                    resolution.win?.let { win ->
                        val settlement = winPresentationStager.settlement(currentGame.tableState, updated.tableState, module, currentGame.aiPlayerIds, win)
                        wins += win to settlement
                        add(winPresentationStager.historyDraft(win, settlement))
                    }
                }
            }
            if (updated.pendingRuleDecision?.participantPlayerIds?.isEmpty() == true) {
                error("Rule decision did not converge after $MAX_AUTOMATIC_RULE_DECISION_STEPS automatic steps")
            }
            check(wins.size <= 1) { "Automatic rule decision produced more than one win" }
            val presentationUpdate = RuleDecisionPresentationUpdate(
                matchId = currentGame.matchId,
                openingGeneration = updated.openingGeneration,
                previous = currentGame.tableState,
                current = updated.tableState,
                steps = presentationSteps,
            )
            val win = wins.singleOrNull()
            val concluded = win?.let { (_, settlement) -> updated.copy(concludedWinSettlement = settlement) } ?: updated
            concluded to AutomaticRuleDecisionUpdate(
                historyDrafts = drafts + listOfNotNull(presentationUpdate.historyDraft()),
                presentationUpdate = presentationUpdate,
                win = win,
            )
        }
        if (update.changed) {
            update.presentationUpdate?.let { presentation ->
                update.win?.let { (win, settlement) ->
                    credential?.let { winPresentationStager.stage(it, presentation.current, win, settlement) }
                }
            }
        }
        return update.changed
    }

    /**
     * 一次自動規則選擇收斂所產生的歷史事實。
     *
     * @property historyDrafts 此次收斂需要記錄的自動步驟事實。
     * @property presentationUpdate 此次收斂的桌況差異。沒有待處理步驟時為 null。
     * @property win 自動步驟直接成立的和牌，以及交易內建立、牌譜與畫面共用的結算呈現。沒有時為 null。
     */
    private data class AutomaticRuleDecisionUpdate(
        val historyDrafts: List<HistoryEventDraft>,
        val presentationUpdate: RuleDecisionPresentationUpdate? = null,
        val win: Pair<RuleDecisionWin, WinSettlementPresentationRequest>? = null,
    ) {
        /** 是否至少完成一個選擇步驟。 */
        val changed: Boolean get() = historyDrafts.isNotEmpty()
    }

    private companion object {
        /** 單次呼叫最多自動收斂的步驟數，避免錯誤 resolver 無限產生空參與者步驟。 */
        const val MAX_AUTOMATIC_RULE_DECISION_STEPS: Int = 128
    }
}
