package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionActionState
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.ExhaustedWallRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTileSetAsideUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExplicitDecisionAdoption
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.reportedExhaustedWall
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.publishAdoptedSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 以一個執行環境的對局流程服務實作 [ExtensionGameCommandContext]。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @param moduleRegistry 依對局設定取得規則模組。
 * @param handSortPreferenceStore 查詢玩家是否啟用自動整理手牌。
 * @param postActionExhaustiveDrawResolverRegistry 動作完成後主動觸發途中流局的判定 registry。
 * @property presentationPublisher 對局呈現通知服務。
 * @param componentRegistry 本環境已凍結的組件與效果來源。
 * @param ids 反應視窗與搶和視窗識別碼的來源。
 */
class DefaultExtensionGameCommandContext(
    private val gameRepository: GameRepository,
    moduleRegistry: MahjongModuleRegistry,
    handSortPreferenceStore: HandSortPreferenceStore,
    postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    componentRegistry: ComponentRegistry,
    ids: IdSource = IdSource.RANDOM,
) : ExtensionGameCommandContext {
    /** 宣告並捨牌的共用流程。 */
    private val declareAndDiscardUseCase = DeclareAndDiscardUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        handSortPreferenceStore = handSortPreferenceStore,
        postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
        presentationPublisher = presentationPublisher,
        componentRegistry = componentRegistry,
        ids = ids,
    )

    /** 移出手牌的共用流程。 */
    private val declareTileSetAsideUseCase = DeclareTileSetAsideUseCase(
        gameRepository = gameRepository,
        moduleRegistry = moduleRegistry,
        presentationPublisher = presentationPublisher,
        componentRegistry = componentRegistry,
        ids = ids,
    )

    override suspend fun declareAndDiscard(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        tileId: Uuid,
    ): Outcome<Unit, GameError> = declareAndDiscardUseCase(gameId = gameId, playerId = playerId, action = action, tileId = tileId)

    override suspend fun declareTileSetAside(gameId: Uuid, playerId: Uuid, action: GameAction.Extension): Outcome<Unit, GameError> = declareTileSetAsideUseCase(gameId = gameId, playerId = playerId, action = action)

    /**
     * 動作的寫入表明它採用了 [playerId] 的決策，見 [ExplicitDecisionAdoption]：
     *
     * - 牌桌確實改變時才有採用的寫入；[transform] 回傳相同的牌桌時照常回傳成功，但不算採用。
     * - 成功時（包括牌桌沒有改變）在交易鎖釋放後排入動作的宣告呈現。
     * - [transform] 回傳的 [GameError.WallExhausted] 的場地與依據都等於交易讀到的局面時，同一筆寫入記錄牌山已摸完，
     *   見 [ExhaustedWallRecording]；不符時照一般錯誤處理、不寫入。
     * - 是否記錄活動另依命令的完成標記判斷，見 [CommandWriteGuard.complete]。
     */
    override suspend fun applyAction(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        transform: (ExtensionActionState) -> Outcome<TableState, GameError>,
    ): Outcome<Unit, GameError> {
        val outcome = withContext(ExplicitDecisionAdoption(playerId)) { applyActionWrite(gameId, playerId, action, transform) }
        return if (outcome is Outcome.Error) outcome else Outcome.Success(Unit)
    }

    /**
     * 建立成功時排入動作宣告呈現的動作，交給寫入的 `afterReleased` 與 `afterUnchanged`。
     *
     * @param gameId 對局識別碼。
     * @param playerId 執行動作的玩家。
     * @param action 宣告的動作。
     * @return 寫入的提交後參數。
     */
    private fun announcement(gameId: Uuid, playerId: Uuid, action: GameAction.Extension): (Game?, Outcome<Game, GameError>) -> (() -> Unit)? = presentationPublisher.publishAdoptedSteps(gameId) { applied ->
        listOf(TableStep(applied.tableState, listOf(TableStepEvent.ActionDeclared(playerId, action))))
    }

    /**
     * [applyAction] 的權威寫入。
     *
     * @param gameId 對局識別碼。
     * @param playerId 執行動作的玩家。
     * @param action 執行的動作。
     * @param transform 算出套用後的牌桌狀態。
     * @return 寫入的對局，或拒絕的原因。
     */
    private suspend fun applyActionWrite(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        transform: (ExtensionActionState) -> Outcome<TableState, GameError>,
    ): Outcome<Game, GameError> = gameRepository.updateGameConcluding<Outcome<Game, GameError>>(
        gameId = gameId,
        history = { before, after, result ->
            if (result is Outcome.Success && before != null && after != null) {
                listOf(acceptedActionHistoryDraft(playerId, action, before.tableState, after.tableState))
            } else {
                emptyList()
            }
        },
        afterReleased = announcement(gameId, playerId, action),
        afterUnchanged = announcement(gameId, playerId, action),
        exhaustedWall = ::reportedExhaustedWall,
    ) { game ->
        when {
            game == null -> null to Outcome.Error(GameError.GameNotFound(gameId))
            game.tableState.players.none { it.id == playerId } -> game to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))
            game.isMatchOver || game.pendingTransition != null || game.pendingRuleDecision != null ->
                game to Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
            else -> when (val result = transform(GameActionState(game))) {
                is Outcome.Success -> game.copy(tableState = result.value).let { applied -> applied to Outcome.Success(applied) }
                is Outcome.Error -> game to result
            }
        }
    }.result

    /**
     * 交易讀到的對局中，提供給擴充動作的部分。
     *
     * @param game 交易讀到的對局。
     */
    private class GameActionState(game: Game) : ExtensionActionState {
        override val tableState: TableState = game.tableState
        override val wallExhausted: GameError.WallExhausted = GameError.WallExhausted(game.id, RoundDecisionBasis.of(game))
    }
}
