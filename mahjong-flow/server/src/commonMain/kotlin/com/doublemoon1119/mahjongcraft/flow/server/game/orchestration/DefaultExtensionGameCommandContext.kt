package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GameEventPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareTileSetAsideUseCase
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 以一個執行環境的對局流程服務實作 [ExtensionGameCommandContext]。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @param moduleRegistry 依對局設定取得規則模組。
 * @property snapshotSynchronizer 對局快照同步服務。
 * @param handSortPreferenceStore 查詢玩家是否啟用自動整理手牌。
 * @param postActionExhaustiveDrawResolverRegistry 動作完成後主動觸發途中流局的判定 registry。
 * @property eventPublisher 對局通知服務。
 * @property presentationPublisher 對局呈現通知服務。
 * @param componentRegistry 本環境已凍結的組件與效果來源。
 */
class DefaultExtensionGameCommandContext(
    private val gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    handSortPreferenceStore: HandSortPreferenceStore,
    postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    private val eventPublisher: GameEventPublisher,
    private val presentationPublisher: GamePresentationPublisher,
    componentRegistry: ComponentRegistry,
) : ExtensionGameCommandContext {
    /** 宣告並捨牌的共用流程。 */
    private val declareAndDiscardUseCase = DeclareAndDiscardUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        snapshotSynchronizer = snapshotSynchronizer,
        handSortPreferenceStore = handSortPreferenceStore,
        postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
        eventPublisher = eventPublisher,
        presentationPublisher = presentationPublisher,
        componentRegistry = componentRegistry,
    )

    /** 移出手牌的共用流程。 */
    private val declareTileSetAsideUseCase = DeclareTileSetAsideUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        snapshotSynchronizer = snapshotSynchronizer,
        eventPublisher = eventPublisher,
        presentationPublisher = presentationPublisher,
        componentRegistry = componentRegistry,
    )

    override suspend fun declareAndDiscard(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        tileId: Uuid,
    ): Outcome<Unit, GameError> = declareAndDiscardUseCase(gameId = gameId, playerId = playerId, action = action, tileId = tileId)

    override suspend fun declareTileSetAside(gameId: Uuid, playerId: Uuid, action: GameAction.Extension): Outcome<Unit, GameError> = declareTileSetAsideUseCase(gameId = gameId, playerId = playerId, action = action)

    override suspend fun applyAction(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        transform: (Game) -> Outcome<TableState, GameError>,
    ): Outcome<Unit, GameError> {
        val outcome = gameRepository.updateGame<Outcome<TableState, GameError>>(
            gameId = gameId,
            history = { before, after, result ->
                if (result is Outcome.Success && before != null && after != null) {
                    listOf(acceptedActionHistoryDraft(playerId, action, before.tableState, after.tableState))
                } else {
                    emptyList()
                }
            },
        ) { game ->
            when {
                game == null -> null to Outcome.Error(GameError.GameNotFound(gameId))
                game.tableState.players.none { it.id == playerId } -> game to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))
                game.isMatchOver || game.pendingTransition != null || game.pendingRuleDecision != null ->
                    game to Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                else -> when (val result = transform(game)) {
                    is Outcome.Success -> game.copy(tableState = result.value) to result
                    is Outcome.Error -> game to result
                }
            }
        }
        val tableState = when (outcome) {
            is Outcome.Error -> return outcome
            is Outcome.Success -> outcome.value
        }
        snapshotSynchronizer.syncAll(gameId)
        eventPublisher.publishToAllObservers(
            gameId = gameId,
            seatedPlayerIds = tableState.players.map { it.id },
            actorId = playerId,
            action = action,
        )
        presentationPublisher.publishTableSteps(
            gameId = gameId,
            steps = listOf(TableStep(tableState, listOf(TableStepEvent.ActionDeclared(playerId, action)))),
        )
        return Outcome.Success(Unit)
    }
}
