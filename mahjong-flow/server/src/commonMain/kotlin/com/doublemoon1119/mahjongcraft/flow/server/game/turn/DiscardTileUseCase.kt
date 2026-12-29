package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isOwnTurnWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.publishAdoptedSteps
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 捨牌的實例化用例。
 *
 * 負責處理玩家的捨牌請求，包含回合驗證、手牌與牌河狀態更新，以及快照與事件的同步。
 *
 * - 放棄自摸、打牌後的規則處理與其他玩家的反應，和宣告並捨牌共用 [DiscardSteps]。
 * - 規則可透過 [MahjongRuleModule.discardableTileIds] 限定這次可以打出的牌。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的合法動作判定器。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌，見該類別 KDoc。
 * @param postActionExhaustiveDrawResolverRegistry 捨牌完成後主動觸發途中流局的判定 registry。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @param componentRegistry 正式組件定義與純效果來源。
 * @param ids 反應視窗識別碼的來源。
 */
class DiscardTileUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    componentRegistry: ComponentRegistry,
    ids: IdSource = IdSource.RANDOM,
) {
    /** 打出一張牌的共用步驟。 */
    private val discardSteps = DiscardSteps(postActionExhaustiveDrawResolverRegistry, componentRegistry, ids)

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

                        // 規則可以限定這次可以打出哪些牌。
                        val discardable = module.discardableTileIds(state, state.currentPlayer)
                        if (discardable != null && tileId !in discardable) {
                            return@updateConcluding state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Discard(tileId)))
                        }

                        val discardedTile = discardResult.tile
                        val organizedHand = handSortPreferenceStore.arrange(playerId, discardResult.hand, module.tileOrder)
                        val updatedPlayer = discardSteps.discard(
                            state = state,
                            player = state.currentPlayer,
                            tile = discardedTile,
                            remainingHand = organizedHand,
                            module = module,
                            canTsumo = {
                                module.createLegalActionValidator()
                                    .getLegalActions(LegalActionContext.ownTurn(state, playerId))
                                    .any { it is GameAction.Tsumo }
                            },
                        )
                        val stateAfterDiscard = state.copy(
                            players = state.players.map { if (it.id == playerId) updatedPlayer else it },
                            discardOrder = state.discardOrder + tileId,
                        )
                        when (val concluded = discardSteps.conclude(stateAfterDiscard, playerId, discardedTile, module)) {
                            is Outcome.Error -> state to concluded
                            is Outcome.Success -> concluded.value.tableState to concluded
                        }
                    }
                }
            }
        }

        if (outcome is Outcome.Error) return outcome
        return Outcome.Success(Unit)
    }
}
