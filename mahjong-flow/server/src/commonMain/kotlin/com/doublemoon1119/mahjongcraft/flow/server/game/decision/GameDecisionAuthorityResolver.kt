package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import kotlin.uuid.Uuid

/**
 * 依權威 [Game] 桌況解析目前需要做出決策的玩家與階段。
 *
 * @property actionContextResolver 玩家目前操作情境的權威解析器。
 * @property automaticDecisionEvaluator 檢查已啟用自動操作是否能立即執行。未提供時不可在本解析器中評估此類玩家。
 */
class GameDecisionAuthorityResolver(
    private val actionContextResolver: PlayerActionContextResolver = PlayerActionContextResolver(),
    private val automaticDecisionEvaluator: AutomaticDecisionEvaluator? = null,
) {
    /**
     * 解析目前所有尚未完成、需要計時的玩家決策。
     *
     * - reaction 與 chankan 視窗可同時包含多位玩家。
     * - 一般回合只有目前玩家，且尚未執行的機械摸牌不視為需要思考時間的決策。
     * - 一律排除 AI 玩家。思考時間只對真人玩家有意義，AI 的決策由 `AiTurnDriver` 在
     *   [GameFlowCoordinator.driveAutomatedPlayers] 內同步解析，不涉及等待。
     * - 排除強制自動操作名單內的玩家。
     * - 沒有規則選擇視窗時，另外排除已啟用、而且現在就有可執行動作的自動操作的玩家。
     * - 被排除的玩家仍可能有決策，見 [currentDecision]。
     *
     * @param game 目前的權威遊戲狀態。
     * @return 以玩家識別碼索引的決策身分，只包含真人玩家。對局已結束，或正在等待續打的和牌呈現時一律回傳空 map。規則選擇視窗
     *   開著時只回傳尚未提交的參與者，即使本局已排定結算交接也一樣。沒有視窗而已進入結算交接時回傳空 map。
     * @throws IllegalStateException 需要計時的玩家沒有決策身分時。這是解析不一致的流程缺陷。
     */
    fun resolve(game: Game): Map<Uuid, PlayerDecisionIdentity> = resolvePhases(game).mapValues { (playerId, phase) ->
        val identity = checkNotNull(game.playerDecisionIdentity(playerId, actionContextResolver)) { "A timed player has no decision identity" }
        check(identity.phase == phase) { "A timed player's decision identity has another phase" }
        identity
    }

    /**
     * [playerId] 目前在 [game] 正在做的決策，不看計時資格（強制自動操作與自動操作設定）。
     *
     * @param game 目前的權威遊戲狀態。
     * @param playerId 玩家識別碼。
     * @return 決策身分，見 [playerDecisionIdentity]。沒有在等這位玩家時為 null。
     */
    fun currentDecision(game: Game, playerId: Uuid): PlayerDecisionIdentity? = game.playerDecisionIdentity(playerId, actionContextResolver)

    /**
     * 解析需要計時的玩家與決策種類，篩選條件見 [resolve]。
     *
     * @param game 目前的權威遊戲狀態。
     * @return 以玩家識別碼索引的決策種類。
     */
    private fun resolvePhases(game: Game): Map<Uuid, PlayerDecisionPhase> {
        if (game.isMatchOver || game.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return emptyMap()
        val state = game.tableState
        val humanPlayerIds = state.players.filterNot { game.isAi(it.id) }.mapTo(mutableSetOf()) { it.id }
        game.pendingRuleDecision?.let { decision ->
            val phase = when (decision.step.timeSource) {
                RuleDecisionTimeSource.RULE_DECISION_TIME -> PlayerDecisionPhase.RULE_DECISION
                RuleDecisionTimeSource.ACTION_TIME -> PlayerDecisionPhase.RULE_ACTION
            }
            return decision.participantPlayerIds
                .filter { it in humanPlayerIds }
                .filterNot { it in decision.completedPlayerIds }
                .filterNot { it in game.forcedAutoPlayPlayerIds }
                .associateWith { phase }
        }
        if (game.pendingTransition != null) return emptyMap()
        return actionContextResolver.resolve(state)
            .filterKeys { it in humanPlayerIds && it !in game.forcedAutoPlayPlayerIds }
            .filterKeys { playerId ->
                val evaluator = automaticDecisionEvaluator
                if (evaluator == null) {
                    require(game.enabledAutomaticControlIdsByPlayerId[playerId].isNullOrEmpty()) {
                        "AutomaticDecisionEvaluator is required when automatic controls are enabled"
                    }
                    true
                } else {
                    !evaluator.hasAutomaticControls(game, playerId) || evaluator.evaluate(game, playerId)?.immediateAction == null
                }
            }
            .mapValues { it.value.phase }
    }
}
