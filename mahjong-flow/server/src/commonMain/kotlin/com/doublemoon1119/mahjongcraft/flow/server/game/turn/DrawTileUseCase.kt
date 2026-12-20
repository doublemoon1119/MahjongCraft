package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isDrawWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.updateTableStateWithBasis
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleComponentChecker
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DrawFollowUpApplier
import com.doublemoon1119.mahjongcraft.flow.server.game.step.publishAdoptedSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.step.recordingPresentedSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.step.tableSteps
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.DrawSource
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.internal.drawFromLiveWall
import kotlin.uuid.Uuid

/**
 * 摸牌的實例化用例。
 *
 * 負責處理玩家的摸牌請求，包含回合驗證、牌山狀態更新以及快照與事件的同步。摸牌後在同一筆寫入內交給
 * [DrawFollowUpApplier] 依規則自動處理，例如摸到花牌時自動移出並補牌。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的規則模組。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @property componentRegistry 正式組件定義與純效果來源。
 * @property ids 搶和視窗識別碼的來源。
 */
class DrawTileUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val componentRegistry: ComponentRegistry,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 執行摸牌邏輯。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起摸牌請求的玩家 Uuid。
     * @return 摸牌結果，成功時為 [Unit]，失敗時為 [GameError]。
     */
    suspend operator fun invoke(gameId: Uuid, playerId: Uuid): Outcome<Unit, GameError> {
        // 1. 以原子方式讀取桌況、驗證業務規則並寫回
        val presented: (DrawResult) -> List<TableStep> = { value -> value.followUp.tableSteps(playerId, value.drawnState) }
        val (outcome) = gameRepository.updateTableStateWithBasis(
            gameId = gameId,
            history = recordingPresentedSteps(presented) { before, after, value ->
                listOf(acceptedActionHistoryDraft(playerId, GameAction.Draw, before, after, listOf(value.drawnTile.id))) +
                    value.followUp.historyDrafts(playerId, before, after)
            },
            afterReleased = presentationPublisher.publishAdoptedSteps(gameId, presented),
            actionPayments = { it.followUp.actionPayments },
        ) { state, basis ->
            when {
                state == null -> state to Outcome.Error(GameError.GameNotFound(gameId))
                state.players.none { it.id == playerId } ->
                    state to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))
                state.currentPlayer.id != playerId ->
                    state to Outcome.Error(GameError.NotPlayersTurn(playerId, gameId))
                !state.isDrawWindowOpenFor(playerId) ->
                    state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Draw))
                else -> {
                    val draw = state.drawFromLiveWall(playerId)
                    if (draw == null) {
                        state to Outcome.Error(GameError.WallExhausted(gameId, checkNotNull(basis)))
                    } else {
                        val module = moduleRegistry.getModule(state.config)
                        val drawnPlayer = draw.tableState.currentPlayer
                        val updatedPlayer = RuleComponentChecker(componentRegistry, module.id).applyPlayerPatch(
                            tableState = state,
                            player = drawnPlayer,
                            patch = module.onPlayerDrew(drawnPlayer),
                            source = "onPlayerDrew",
                        )
                        val drawnState = draw.tableState.copy(players = draw.tableState.players.map { if (it.id == playerId) updatedPlayer else it })
                        val followUp = DrawFollowUpApplier.run(drawnState, playerId, DrawSource.LiveWall, listOf(draw.tile), module, componentRegistry = componentRegistry, ids = ids)

                        followUp.tableState to Outcome.Success(DrawResult(draw.tile, drawnState, followUp))
                    }
                }
            }
        }

        if (outcome is Outcome.Error) return outcome
        return Outcome.Success(Unit)
    }

    /**
     * 寫入區塊內部使用的中繼結果。
     *
     * @property drawnTile 這次從活牌摸到的牌。
     * @property drawnState 摸牌之後、自動處理之前的桌況。
     * @property followUp 摸牌之後的自動處理。它的桌況是這次交易提交的權威桌況。
     */
    private data class DrawResult(
        val drawnTile: IdentifiedTile,
        val drawnState: TableState,
        val followUp: DrawFollowUpApplier.Result,
    )
}
