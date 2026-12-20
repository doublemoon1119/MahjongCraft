package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isOwnTurnWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withOwnedPresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.step.recordAbortiveDraw
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 宣告由規則模組提供之途中流局原因的實例化用例。
 *
 * 是否合法完全交給該規則模組自己的 `LegalActionValidator`：現在
 * [GameAction.ExhaustiveDraw] 是不是合法動作——這裡不重新實作么九牌計數或第一巡判斷：
 * 規則各自定義成立條件，流程重做一次判斷會與規則的判定分歧。九種九牌屬於途中流局：不結算任何點數、供託延續到下一局（不呼叫
 * `collectStickPot`），莊家是否連莊則交由 [MahjongRuleModule.resolveRoundTransition] 判定。
 * 這裡直接把 `getLegalActions` 回傳的 [GameAction.ExhaustiveDraw] 實例本身（含其規則無關的 `reason` 屬性）
 * 記錄進**全員**的 `actionHistory`，保留完整的流局事實。
 *
 * 宣告的寫入結束本局並同筆寫入流局摘要，它自己交接本局的流局呈現：
 *
 * - 先以含版本的讀取取得場次與載入代數，取得本局結算呈現的預備，再在只屬於這次載入這一場的範圍內寫入；中間讀檔時寫入被拒。
 *   預備是這筆寫入自己的預備：自動命令的寫入核對呈現忙碌時不算它，其他預備照算。
 * - 寫入被採用時，以交易讀到的桌況、採用的對局、接受的原因、AI 名單與保存的公開手牌排入流局呈現，沒有聽牌名單；
 *   在交易鎖釋放後、這個用例返回之前排入，呼叫端在寫入之後被取消也照常排入。
 * - 返回時釋放預備：排入之後才釋放，恢復流程在排入之前看到呈現忙碌而不接續。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的合法動作判定器。
 * @property presentationPublisher 取得本局結算呈現的預備。
 * @property drawPresentation 排入流局結算呈現。
 */
class DeclareAbortiveDrawUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val drawPresentation: ExhaustiveDrawSettlementPresentationService,
) {
    /**
     * 執行指定原因的途中流局宣告邏輯。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起宣告的玩家 Uuid。
     * @param reason 玩家選擇的途中流局原因。
     * @return 宣告結果，成功時為 [Unit]，失敗時為 [GameError]。
     */
    suspend operator fun invoke(
        gameId: Uuid,
        playerId: Uuid,
        reason: ExhaustiveDrawReason,
    ): Outcome<Unit, GameError> {
        val read = gameRepository.getGameVersioned(gameId)
        val current = read.game ?: return Outcome.Error(GameError.GameNotFound(gameId))
        val reservation = presentationPublisher.reserveRoundConclusion(gameId, current.matchId)
        try {
            val outcome = withOwnedPresentationReservation(gameId, reservation) {
                withExpectedMatch(gameId, current.matchId, read.version.loadGeneration) { declare(gameId, playerId, reason) }
            }
            return if (outcome is Outcome.Error) outcome else Outcome.Success(Unit)
        } finally {
            reservation.release()
        }
    }

    /**
     * 以原子方式讀取桌況、驗證並寫入宣告。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起宣告的玩家 Uuid。
     * @param reason 玩家選擇的途中流局原因。
     * @return 接受的宣告，或拒絕的錯誤。
     */
    private suspend fun declare(gameId: Uuid, playerId: Uuid, reason: ExhaustiveDrawReason): Outcome<Declared, GameError> = gameRepository.updateGameConcluding(
        gameId = gameId,
        source = RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION,
        history = { before, after, result ->
            if (result is Outcome.Success && before != null && after != null) {
                listOf(
                    element = acceptedActionHistoryDraft(
                        actorPlayerId = playerId,
                        action = GameAction.ExhaustiveDraw(result.value.reason),
                        before = before.tableState,
                        after = after.tableState,
                    ),
                ) + after.roundCompletion?.let(RoundAccountingRecording::totalHistoryDrafts).orEmpty()
            } else {
                emptyList<HistoryEventDraft>()
            }
        },
        afterReleased = { adopted, result ->
            // 只有登記接受、掛上本局結算後待完成流程的宣告才排入。
            if (adopted != null && result is Outcome.Success && adopted.pendingTransition is PendingGameTransition.BeginRoundEndDecision) {
                presentation(adopted, result.value)
            } else {
                null
            }
        },
    ) { game ->
        val state = game?.tableState
        when {
            game == null || state == null -> null to Outcome.Error(GameError.GameNotFound(gameId))
            state.players.none { it.id == playerId } ->
                game to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))

            state.currentPlayer.id != playerId ->
                game to Outcome.Error(GameError.NotPlayersTurn(playerId, gameId))

            !state.isOwnTurnWindowOpenFor(playerId) || state.currentPlayer.hand.lastDrawn == null ->
                game to Outcome.Error(GameError.UnsupportedAction(gameId, playerId))

            else -> {
                val module = moduleRegistry.getModule(state.config)

                val legalActions = module.createLegalActionValidator().getLegalActions(
                    context = LegalActionContext.ownTurn(state, playerId),
                )
                val exhaustiveDraw = legalActions.filterIsInstance<GameAction.ExhaustiveDraw>()
                    .firstOrNull { it.reason == reason }
                    ?: return@updateGameConcluding game to Outcome.Error(GameError.UnsupportedAction(gameId, playerId))

                // 途中流局不結算點數，並把 ExhaustiveDraw 記錄進全員的 actionHistory；莊家是否連莊
                // 由規則模組依完整結果情境決定。
                val newState = state.recordAbortiveDraw(exhaustiveDraw.reason, declarerId = playerId, module = module)

                val transitionDirective = module.resolveRoundTransition(
                    context = RoundTransitionContext(
                        tableState = newState,
                        outcomeId = exhaustiveDraw.reason.id,
                        classification = RoundCompletionClassification.ABORTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        responsiblePlayerIds = emptySet(),
                        exhaustiveDrawReason = exhaustiveDraw.reason,
                    ),
                )

                game.copy(
                    tableState = newState,
                    roundCompletion = RoundCompletionSummary(
                        outcomeId = exhaustiveDraw.reason.id,
                        classification = RoundCompletionClassification.ABORTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = transitionDirective,
                        settledScoresByPlayerId = newState.players.associate { it.id to it.score },
                        nextComboCountOverride = null,
                        roundTotal = RoundAccountingRecording.totalAfterRoundEnd(game.copy(tableState = newState), emptyMap(), module.settlementPaymentReasonIds),
                    ),
                ) to Outcome.Success(Declared(exhaustiveDraw.reason, state))
            }
        }
    }.result

    /**
     * 建立排入流局呈現的動作。
     *
     * @param adopted 採用的對局。
     * @param declared 接受的宣告。
     * @return 排入流局呈現的動作。
     */
    private fun presentation(adopted: Game, declared: Declared): () -> Unit = {
        drawPresentation.publish(
            gameId = adopted.id,
            matchId = adopted.matchId,
            openingGeneration = adopted.openingGeneration,
            previousState = declared.previousState,
            currentState = adopted.tableState,
            aiPlayerIds = adopted.aiPlayerIds,
            reasonId = declared.reason.id,
            tenpaiPlayerIds = null,
            revealedHands = adopted.tableState.revealedHandSettlements,
            earlierWinSettlements = adopted.deferredWinSettlements,
            roundTotal = adopted.roundCompletion?.roundTotal,
        )
    }

    /**
     * 接受的宣告。
     *
     * @property reason 接受的途中流局原因。
     * @property previousState 宣告交易讀到的桌況。
     */
    private data class Declared(val reason: ExhaustiveDrawReason, val previousState: TableState)
}
