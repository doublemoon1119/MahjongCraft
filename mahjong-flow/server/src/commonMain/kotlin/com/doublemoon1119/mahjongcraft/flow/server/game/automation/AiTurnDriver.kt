package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isDrawWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContext
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.outsideRule
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DiscardReactionOptionsResolver
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 找出目前桌況下一個該行動的 AI 玩家，並算出它的命令，供 [GameFlowCoordinator] 驅動 AI 玩家自動出手。
 *
 * 分成兩段，都不讀寫權威狀態：
 * - [capture]：依呼叫端讀到的同一份 [Game] 找出該問誰，並備齊策略需要的資料。
 * - [decide]：只用 [AiTurnRequest] 內的資料問策略，丟出可隔離的例外或逾時時，改用依同一份桌況產生的安全代操作。
 *
 * 不負責把命令套用到桌況，那是呼叫端（[GameFlowCoordinator]）的事；這裡不依賴 [GameActionRouter] 或協調器本身，避免循環依賴。
 * 規則模組與策略都從正式啟動後已凍結的登記中心解析，因此計算期間不受登記變動影響。
 *
 * @property getLegalActionsUseCase 依同一次讀取的桌況查詢玩家合法動作清單，直接重用，不重新實作規則判斷。
 * @property aiStrategyRegistry AI 策略登記中心，依 [Game.aiPlayerStrategyKeys] 中每位 AI 玩家的策略識別碼
 *           解析出實際要問的策略——每局、每個 AI 玩家可以各自使用不同策略，不是全伺服器共用一個。
 * @property visibilityPolicy 依 AI 玩家視角建立決策用快照的觀看政策。
 * @property moduleRegistry 規則模組註冊中心，用於提供規則特有但規則中立的決策限制。
 * @property decisionExecutor 在 AI 專用的調度器上呼叫策略，策略丟出可隔離的例外或逾時時使用合法代操作。
 * @property commandResolver 依目前階段與規則限制產生安全的後備命令。
 * @property actionContextResolver 玩家目前操作情境的權威解析器。
 */
class AiTurnDriver(
    private val getLegalActionsUseCase: GetLegalActionsUseCase,
    private val aiStrategyRegistry: MahjongAiStrategyRegistry,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val moduleRegistry: MahjongModuleRegistry,
    private val decisionExecutor: AiDecisionExecutor,
    private val commandResolver: AutomaticGameCommandResolver,
    private val actionContextResolver: PlayerActionContextResolver = PlayerActionContextResolver(),
) {
    /**
     * 依 [game] 找出下一個該行動的 AI 玩家，備齊這次決策需要的資料。
     *
     * - 判斷順序（搶和反應 → 捨牌反應 → 自己回合）由 [PlayerActionContextResolver] 統一解析。
     * - 摸牌（[GameCommand.Draw]）不經過策略，直接成為固定請求。它是每位玩家回合開始時都必須做的機械動作。
     *
     * @param game 呼叫端讀到的權威遊戲，也是這次決策的依據。
     * @return 這次決策的請求。對局已結束、有規則選擇視窗，或沒有 AI 需要行動時為 null。
     */
    suspend fun capture(game: Game): AiTurnRequest? {
        if (game.isMatchOver) return null
        if (game.pendingRuleDecision != null) return null
        val state = game.tableState

        val context = actionContextResolver.resolve(state).values.firstOrNull { context ->
            game.isAi(context.playerId)
        }
        if (context != null) {
            val phase = when (context) {
                is PlayerActionContext.RobbingReaction -> AiDecisionPhase.RespondingToRobbing
                is PlayerActionContext.DiscardReaction -> AiDecisionPhase.RespondingToDiscard
                is PlayerActionContext.OwnTurn -> AiDecisionPhase.OwnTurn
            }
            return strategyRequest(game, context.playerId, phase)
        }

        val current = state.currentPlayer
        if (game.isAi(current.id) && state.isDrawWindowOpenFor(current.id)) {
            return AiTurnRequest.Fixed(playerId = current.id, basis = game, command = GameCommand.Draw)
        }

        return null
    }

    /**
     * 依 [request] 算出這次的命令。固定請求直接回傳它的命令。
     *
     * 策略請求經 [decisionExecutor] 問策略；策略丟出可隔離的例外、逾時或舊工作尚未結束而無法再次詢問時，使用與真人逾時相同、
     * 依 [AiTurnRequest.basis] 的桌況產生的安全代操作。
     *
     * @param request [capture] 產生的請求。
     * @return 決定的命令。這一局已有策略呼叫正在計算時為 null。
     * @throws RuleContractViolationException 需要後備命令時沒有安全的後備命令。
     */
    suspend fun decide(request: AiTurnRequest): AiTurnDecision? {
        val command = when (request) {
            is AiTurnRequest.Fixed -> request.command

            is AiTurnRequest.Strategy -> decisionExecutor.decide(
                gameId = request.basis.id,
                matchId = request.basis.matchId,
                playerId = request.playerId,
                strategyKey = request.strategyKey,
                decide = { request.strategy.decideGameCommand(request.context) },
                fallback = {
                    commandResolver.resolve(request.basis.tableState, request.playerId)
                        ?: throw RuleContractViolationException(
                            reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                            diagnostic = "AI ${request.playerId} in game ${request.basis.id} has no safe fallback command for ${request.context.phase}",
                        )
                },
            ) ?: return null
        }
        return AiTurnDecision(request.playerId, command, basis = request.basis)
    }

    /**
     * 依 [aiId] 在 [Game.aiPlayerStrategyKeys] 的策略 key 從 [aiStrategyRegistry] 解析出策略，並組出 [AiDecisionContext]。
     *
     * @param game 決策所依據的權威遊戲。
     * @param aiId 要決策的 AI 玩家。
     * @param phase 玩家目前需要決策的階段。
     * @return 問策略的請求。
     */
    private suspend fun strategyRequest(
        game: Game,
        aiId: Uuid,
        phase: AiDecisionPhase,
    ): AiTurnRequest.Strategy {
        val state = game.tableState
        val legalActionsResult = getLegalActionsUseCase.resolve(state, aiId)
        val legalActions = (legalActionsResult as? Outcome.Success)?.value ?: emptyList()
        val player = state.players.first { it.id == aiId }
        val strategyKey = game.aiPlayerStrategyKeys[aiId]
        val module = moduleRegistry.getModule(state.config)
        val context = AiDecisionContext(
            snapshot = outsideRule { visibilityPolicy.snapshotFor(game, aiId) },
            selfId = aiId,
            phase = phase,
            legalActions = legalActions,
            discardableTileIds = module.discardableTileIds(state, player),
            reactionId = when (phase) {
                AiDecisionPhase.RespondingToDiscard -> state.pendingReaction?.id
                AiDecisionPhase.RespondingToRobbing -> state.pendingRobbingReaction?.id
                else -> null
            },
            discardReactionCommands = if (phase == AiDecisionPhase.RespondingToDiscard) {
                val pending = state.pendingReaction
                if (pending == null) {
                    emptyList()
                } else {
                    val discarder = state.players.firstOrNull { it.id == pending.discarderId }
                    val discardedEntry = discarder?.discardPile?.entries?.lastOrNull()
                    if (discarder == null || discardedEntry == null || discardedEntry.isTaken || discardedEntry.tile.id != pending.tileId) {
                        emptyList()
                    } else {
                        DiscardReactionOptionsResolver.resolveCandidates(
                            state = state,
                            module = moduleRegistry.getModule(state.config),
                            playerId = aiId,
                            discarderId = pending.discarderId,
                            discardedTile = discardedEntry.tile,
                        ).map { candidate ->
                            GameCommand.RespondToDiscard(
                                action = candidate.action,
                                reactionId = pending.id,
                                selectedTileIds = candidate.selectedTileIds,
                            )
                        }
                    }
                }
            } else {
                emptyList()
            },
        )
        return AiTurnRequest.Strategy(
            playerId = aiId,
            basis = game,
            strategyKey = strategyKey,
            strategy = aiStrategyRegistry.resolve(strategyKey, module.id),
            context = context,
        )
    }
}
