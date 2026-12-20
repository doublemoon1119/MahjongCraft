package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isOwnTurnWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleComponentChecker
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DiscardReactionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.WallRevealDecisionApplier
import com.doublemoon1119.mahjongcraft.flow.server.game.step.publishAdoptedSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.step.recordAbortiveDraw
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WallRevealCheckpoint
import kotlin.uuid.Uuid

/**
 * 捨牌的實例化用例。
 *
 * 負責處理玩家的捨牌請求，包含回合驗證、手牌與牌河狀態更新，以及快照與事件的同步。
 *
 * - 捨牌後的反應資格與其他會打出一張牌的宣告用例共用，交給 [DiscardReactionResolver] 處理。
 * - 規則可透過 [MahjongRuleModule.discardableTileIds] 限定這次可以打出的牌。
 * - 玩家摸牌後原本可以自摸卻選擇捨牌時，一律呼叫 [MahjongRuleModule.onPlayerDeclinedWin]，由規則決定是否產生後果。
 * - 捨牌套用後呼叫 [MahjongRuleModule.onPlayerDiscarded]，讓規則更新捨牌造成的規則狀態。
 * - 沒有任何人可以吃／碰／槓／榮和這張牌時，另外透過 [postActionExhaustiveDrawResolverRegistry]
 *   檢查是否構成主動觸發的途中流局，例如日麻的四風連打。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的合法動作判定器。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌，見該類別 KDoc。
 * @property postActionExhaustiveDrawResolverRegistry 捨牌完成後主動觸發途中流局的判定 registry。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @property componentRegistry 正式組件定義與純效果來源。
 * @property ids 反應視窗識別碼的來源。
 */
class DiscardTileUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val componentRegistry: ComponentRegistry,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 執行捨牌邏輯。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起捨牌請求的玩家 Uuid。
     * @param tileId 欲捨棄牌的唯一識別碼。
     * @return 捨牌結果，成功時為 [Unit]，失敗時為 [GameError]。
     */
    suspend operator fun invoke(gameId: Uuid, playerId: Uuid, tileId: Uuid): Outcome<Unit, GameError> {
        // 1. 以原子方式讀取桌況、驗證業務規則並寫回
        val (outcome) = gameRepository.updateConcluding(
            gameId = gameId,
            history = { before, after, result ->
                if (result is Outcome.Success && before != null && after != null) {
                    listOf(acceptedActionHistoryDraft(playerId, GameAction.Discard(tileId), before, after, listOf(tileId))) +
                        result.value.abortiveDrawReason?.let { reason ->
                            listOf(acceptedActionHistoryDraft(playerId, GameAction.ExhaustiveDraw(reason), before, after))
                        }.orEmpty()
                } else {
                    emptyList<HistoryEventDraft>()
                }
            },
            afterReleased = presentationPublisher.publishAdoptedSteps(gameId) { value -> listOf(TableStep(value.tableState, emptyList())) },
        ) { state ->
            when {
                state == null -> state to Outcome.Error(GameError.GameNotFound(gameId))
                state.players.none { it.id == playerId } ->
                    state to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))

                state.currentPlayer.id != playerId ->
                    state to Outcome.Error(GameError.NotPlayersTurn(playerId, gameId))

                !state.isOwnTurnWindowOpenFor(playerId) ->
                    state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Discard(tileId)))

                else -> {
                    val discardResult = state.currentPlayer.hand.discardById(tileId)
                    if (discardResult == null) {
                        state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Discard(tileId)))
                    } else {
                        val module = moduleRegistry.getModule(state.config)
                        val ruleComponents = RuleComponentChecker(componentRegistry, module.id)
                        val lastDrawn = state.currentPlayer.hand.lastDrawn

                        // 規則可以限定這次可以打出哪些牌。
                        val discardable = module.discardableTileIds(state, state.currentPlayer)
                        if (discardable != null && tileId !in discardable) {
                            return@updateConcluding state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Discard(tileId)))
                        }

                        val discardedTile = discardResult.tile
                        val organizedHand = if (handSortPreferenceStore.isEnabled(playerId)) {
                            discardResult.hand.organize(module.tileOrder)
                        } else {
                            discardResult.hand
                        }

                        // 摸牌後原本可以自摸卻選擇捨牌，視為放棄和牌，後果交給規則決定。
                        val playerAfterDeclineCheck = if (lastDrawn != null) {
                            val ownTurnActions = module.createLegalActionValidator().getLegalActions(
                                context = LegalActionContext.ownTurn(state, playerId),
                            )
                            if (ownTurnActions.any { it is GameAction.Tsumo }) {
                                ruleComponents.applyPlayerPatch(
                                    tableState = state,
                                    player = state.currentPlayer,
                                    patch = module.onPlayerDeclinedWin(
                                        context = DeclinedWinContext(
                                            tableState = state,
                                            player = state.currentPlayer,
                                            winningTile = lastDrawn,
                                            discarderId = null,
                                            isRobbingKan = false,
                                        ),
                                    ),
                                    source = "onPlayerDeclinedWin",
                                )
                            } else {
                                state.currentPlayer
                            }
                        } else {
                            state.currentPlayer
                        }

                        val playerWithDiscard = playerAfterDeclineCheck
                            .copy(
                                hand = organizedHand,
                                discardPile = playerAfterDeclineCheck.discardPile.discardTile(discardedTile),
                            )
                            .recordAction(GameAction.Discard(tileId))
                        val stateWithDiscard = ruleComponents.initializeCreatedRecords(
                            before = state,
                            after = state.copy(
                                players = state.players.map { if (it.id == playerId) playerWithDiscard else it },
                                discardOrder = state.discardOrder + tileId,
                            ),
                            source = "Discard",
                        )
                        val discardedPlayer = stateWithDiscard.players.first { it.id == playerId }
                        val updatedPlayer = ruleComponents.applyPlayerPatch(
                            tableState = stateWithDiscard,
                            player = discardedPlayer,
                            patch = module.onPlayerDiscarded(discardedPlayer),
                            source = "onPlayerDiscarded",
                        )
                        val updatedPlayers = state.players.map { if (it.id == playerId) updatedPlayer else it }
                        val stateAfterDiscard = state.copy(players = updatedPlayers, discardOrder = state.discardOrder + tileId)

                        val resolved = DiscardReactionResolver.resolve(stateAfterDiscard, module, playerId, discardedTile, ids)
                        if (resolved.pendingReaction != null) {
                            return@updateConcluding resolved to Outcome.Success(DiscardResult(resolved, abortiveDrawReason = null))
                        }

                        // 沒有人可反應：公開牌牆，再檢查是否構成主動觸發的途中流局。
                        val revealResult = WallRevealDecisionApplier.apply(
                            tableState = resolved,
                            checkpoint = WallRevealCheckpoint.AFTER_DISCARD_REACTIONS,
                            module = module,
                            actorPlayerId = playerId,
                            sourceAction = GameAction.Discard(tileId),
                            componentRegistry = componentRegistry,
                        )
                        if (revealResult is WallRevealDecisionApplier.Result.Rejected) {
                            return@updateConcluding state to Outcome.Error(
                                error = GameError.UnsupportedAction(gameId, playerId, revealResult.reasonId),
                            )
                        }
                        revealResult as WallRevealDecisionApplier.Result.Applied
                        val abortiveDrawReason = postActionExhaustiveDrawResolverRegistry.resolve(
                            context = CompletedGameActionContext(
                                actorPlayerId = playerId,
                                action = GameAction.Discard(tileId),
                                tableState = revealResult.tableState,
                            ),
                            ruleModule = module,
                        )
                        val finalState = abortiveDrawReason?.let {
                            revealResult.tableState.recordAbortiveDraw(reason = it, declarerId = null, module = module)
                        } ?: revealResult.tableState
                        finalState to Outcome.Success(DiscardResult(finalState, abortiveDrawReason))
                    }
                }
            }
        }

        if (outcome is Outcome.Error) return outcome
        return Outcome.Success(Unit)
    }

    /**
     * 將捨牌反應結果帶出原子更新區塊。
     *
     * @property tableState 本次交易提交的權威桌況。
     * @property abortiveDrawReason 捨牌完成後主動觸發的途中流局原因。沒有流局時為 null。
     */
    private data class DiscardResult(
        val tableState: TableState,
        val abortiveDrawReason: ExhaustiveDrawReason?,
    )
}
