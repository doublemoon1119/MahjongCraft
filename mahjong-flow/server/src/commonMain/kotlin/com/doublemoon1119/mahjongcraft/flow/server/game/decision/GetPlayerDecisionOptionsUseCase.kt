package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.model.PlayerDecisionOptions
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import kotlin.uuid.Uuid

/**
 * 查詢指定玩家目前完整決策選項的應用層用例。
 *
 * @property gameRepository 權威對局資料倉庫。
 * @property automaticDecisionEvaluator 評估玩家目前自動決策選項的服務。
 */
class GetPlayerDecisionOptionsUseCase(
    private val gameRepository: GameRepository,
    private val automaticDecisionEvaluator: AutomaticDecisionEvaluator,
) {
    /**
     * 查詢合法動作、選牌需求、捨牌分析與決策觸發牌。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 欲查詢的玩家 Uuid。
     * @return 該玩家的完整決策選項。找不到對局或玩家時回傳 [GameError]。
     */
    suspend operator fun invoke(gameId: Uuid, playerId: Uuid): Outcome<PlayerDecisionOptions, GameError> {
        val game = gameRepository.getGame(gameId)
            ?: return Outcome.Error(GameError.GameNotFound(gameId))
        return forGame(game, playerId)
    }

    /**
     * 依已讀到的對局查詢合法動作、選牌需求、捨牌分析與決策觸發牌，不再讀取權威狀態。
     *
     * @param game 已讀到的對局。
     * @param playerId 欲查詢的玩家 Uuid。
     * @return 該玩家的完整決策選項。玩家不在對局中時回傳 [GameError]。
     */
    fun forGame(game: Game, playerId: Uuid): Outcome<PlayerDecisionOptions, GameError> {
        val gameId = game.id
        val player = game.tableState.players.firstOrNull { it.id == playerId }
            ?: return Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))
        return Outcome.Success(
            value = requireNotNull(automaticDecisionEvaluator.evaluate(game, player.id)).options,
        )
    }
}
