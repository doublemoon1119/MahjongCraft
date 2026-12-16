package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import kotlin.uuid.Uuid

/**
 * 將真人玩家啟用的本局自動操作轉換成下一個可執行命令。
 *
 * @property evaluator 依玩家啟用的自動操作政策找出可立即執行的動作。
 * @property commandMapper 將動作與選牌轉換成命令。
 * @property actionContextResolver 解析玩家目前可操作的情境。
 */
class AutomaticDecisionDriver(
    private val evaluator: AutomaticDecisionEvaluator,
    private val commandMapper: GameActionCommandMapper,
    private val actionContextResolver: PlayerActionContextResolver = PlayerActionContextResolver(),
) {
    /**
     * 依 [game] 解析下一個可立即執行的真人自動決策。
     *
     * @param game 要決定命令的對局，命令以它為基準提交。
     * @return 玩家識別碼與命令。對局已結束、尚有待完成流程或規則選擇，或沒有可立即執行的動作時為 null。
     */
    fun resolveNextAction(game: Game): Pair<Uuid, GameCommand>? {
        if (game.isMatchOver || game.pendingTransition != null || game.pendingRuleDecision != null) return null
        val state = game.tableState
        val contexts = actionContextResolver.resolve(state)
        for ((playerId, context) in contexts) {
            if (game.isAi(playerId) || playerId in game.forcedAutoPlayPlayerIds) continue
            if (game.enabledAutomaticControlIdsByPlayerId[playerId].isNullOrEmpty()) continue
            val immediate = evaluator.evaluate(game, playerId)?.immediateAction ?: continue
            val command = requireNotNull(
                commandMapper.toCommand(context, immediate.action, immediate.selectedTileIds),
            ) { "Automatic control policy produced an action that cannot be mapped to a game command" }
            return playerId to command
        }
        return null
    }
}
