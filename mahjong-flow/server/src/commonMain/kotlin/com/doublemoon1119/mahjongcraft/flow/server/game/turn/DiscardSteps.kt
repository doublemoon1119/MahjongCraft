package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleComponentChecker
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DiscardReactionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.WallRevealDecisionApplier
import com.doublemoon1119.mahjongcraft.flow.server.game.step.recordAbortiveDraw
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WallRevealCheckpoint
import kotlin.uuid.Uuid

/**
 * 打出一張牌時共用的步驟，供 [DiscardTileUseCase] 與 [DeclareAndDiscardUseCase] 使用。
 *
 * @property postActionExhaustiveDrawResolverRegistry 捨牌完成後主動觸發途中流局的判定。
 * @property componentRegistry 正式組件定義與純效果來源。
 * @property ids 反應視窗識別碼的來源。
 */
internal class DiscardSteps(
    private val postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry,
    private val componentRegistry: ComponentRegistry,
    private val ids: IdSource,
) {
    /**
     * 把牌打到牌河，並套用規則對捨牌的處理。
     *
     * - 摸牌後原本可以自摸卻選擇捨牌時，先呼叫 [MahjongRuleModule.onPlayerDeclinedWin]，由規則決定後果。
     * - 牌進入牌河後呼叫 [MahjongRuleModule.onPlayerDiscarded]，讓規則更新捨牌造成的規則狀態。
     *
     * @param state 捨牌前的桌況。
     * @param player 捨牌的玩家，取自 [state]。
     * @param tile 打出的牌。
     * @param remainingHand 打出後的手牌。
     * @param module 對局採用的規則模組。
     * @param canTsumo 這次原本可不可以自摸。玩家沒有摸牌時不會呼叫。
     * @return 捨牌後的玩家。
     */
    fun discard(
        state: TableState,
        player: MahjongPlayer,
        tile: IdentifiedTile,
        remainingHand: Hand,
        module: MahjongRuleModule<*>,
        canTsumo: () -> Boolean,
    ): MahjongPlayer {
        val ruleComponents = RuleComponentChecker(componentRegistry, module.id)
        val lastDrawn = player.hand.lastDrawn
        val afterDecline = if (lastDrawn != null && canTsumo()) {
            ruleComponents.applyPlayerPatch(
                tableState = state,
                player = player,
                patch = module.onPlayerDeclinedWin(
                    context = DeclinedWinContext(
                        tableState = state,
                        player = player,
                        winningTile = lastDrawn,
                        discarderId = null,
                        isRobbingKan = false,
                    ),
                ),
                source = "onPlayerDeclinedWin",
            )
        } else {
            player
        }
        val withDiscard = afterDecline
            .copy(hand = remainingHand, discardPile = afterDecline.discardPile.discardTile(tile))
            .recordAction(GameAction.Discard(tile.id))
        val stateWithDiscard = ruleComponents.initializeCreatedRecords(
            before = state,
            after = state.copy(
                players = state.players.map { if (it.id == player.id) withDiscard else it },
                discardOrder = state.discardOrder + tile.id,
            ),
            source = "Discard",
        )
        val discardedPlayer = stateWithDiscard.players.first { it.id == player.id }
        return ruleComponents.applyPlayerPatch(
            tableState = stateWithDiscard,
            player = discardedPlayer,
            patch = module.onPlayerDiscarded(discardedPlayer),
            source = "onPlayerDiscarded",
        )
    }

    /**
     * 開啟其他玩家的反應視窗。沒有人可以反應時公開牌牆，再檢查是否構成主動觸發的途中流局。
     *
     * @param stateAfterDiscard 捨牌與呼叫端的變更都套用後的桌況。
     * @param playerId 捨牌的玩家。
     * @param tile 打出的牌。
     * @param module 對局採用的規則模組。
     * @return 這次捨牌的結果。規則拒絕公開牌牆時為錯誤。
     */
    fun conclude(
        stateAfterDiscard: TableState,
        playerId: Uuid,
        tile: IdentifiedTile,
        module: MahjongRuleModule<*>,
    ): Outcome<ConcludedDiscard, GameError> {
        val resolved = DiscardReactionResolver.resolve(stateAfterDiscard, module, playerId, tile, ids)
        if (resolved.pendingReaction != null) return Outcome.Success(ConcludedDiscard(resolved, abortiveDrawReason = null))
        val action = GameAction.Discard(tile.id)
        val reveal = WallRevealDecisionApplier.apply(
            tableState = resolved,
            checkpoint = WallRevealCheckpoint.AFTER_DISCARD_REACTIONS,
            module = module,
            actorPlayerId = playerId,
            sourceAction = action,
            componentRegistry = componentRegistry,
        )
        val revealed = when (reveal) {
            is WallRevealDecisionApplier.Result.Applied -> reveal.tableState
            is WallRevealDecisionApplier.Result.Rejected -> return Outcome.Error(GameError.UnsupportedAction(stateAfterDiscard.id, playerId, reveal.reasonId))
        }
        val abortiveDrawReason = postActionExhaustiveDrawResolverRegistry.resolve(
            context = CompletedGameActionContext(actorPlayerId = playerId, action = action, tableState = revealed),
            ruleModule = module,
        )
        val finalState = abortiveDrawReason?.let { revealed.recordAbortiveDraw(reason = it, declarerId = null, module = module) } ?: revealed
        return Outcome.Success(ConcludedDiscard(finalState, abortiveDrawReason))
    }
}

/**
 * 一次捨牌的結果。
 *
 * @property tableState 開啟反應視窗、輪到下一位或流局後的桌況。
 * @property abortiveDrawReason 捨牌完成後主動觸發的途中流局原因。沒有流局時為 null。
 */
internal data class ConcludedDiscard(
    val tableState: TableState,
    val abortiveDrawReason: ExhaustiveDrawReason?,
)
