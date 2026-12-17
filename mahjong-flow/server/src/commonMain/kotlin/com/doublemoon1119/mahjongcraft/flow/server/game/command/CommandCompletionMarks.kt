package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isDrawWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandCompletionMark
import kotlin.uuid.Uuid

/**
 * 依真人玩家命令送出時正在做的決策建立 [CommandCompletionMark]：採用時只在玩家仍在做同一個決策時完成它。
 *
 * @property actionContexts 解析玩家在對局上的決策身分。
 */
internal class CommandCompletionMarks(private val actionContexts: PlayerActionContextResolver) {
    /**
     * [playerId] 在 [game] 正在做的決策，用來辨認命令完成的是哪一個決策。
     *
     * - 有決策身分（見 [playerDecisionIdentity]）時就是它。
     * - 否則輪到他摸牌、而且沒有規則選擇、待完成流程，對局也沒有結束時，是這一局在這個決策修訂的摸牌。
     * - 其餘為 null。
     *
     * @param game 對局。
     * @param playerId 玩家。
     * @return 正在做的決策。沒有時為 null。
     */
    private fun pendingDecisionOf(game: Game, playerId: Uuid): PendingPlayerDecision? {
        game.playerDecisionIdentity(playerId, actionContexts)?.let { return PendingPlayerDecision.Identified(it) }
        val drawing = !game.isMatchOver && game.pendingRuleDecision == null && game.pendingTransition == null && game.tableState.isDrawWindowOpenFor(playerId)
        if (!drawing) return null
        return PendingPlayerDecision.AwaitingDraw(
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            openingGeneration = game.openingGeneration,
            decisionRevision = game.decisionRevision,
        )
    }

    /**
     * 依 [game] 上 [playerId] 正在做的決策建立命令的完成標記，見 [CommandCompletionMark]。
     *
     * @param game 命令讀到的對局。
     * @param playerId 送出命令的玩家。
     * @param completion 完成的方式。
     * @return 完成標記。玩家沒有正在做的決策時為 null。
     */
    fun of(game: Game, playerId: Uuid, completion: DecisionCompletion): CommandCompletionMark? {
        val sent = pendingDecisionOf(game, playerId) ?: return null
        return CommandCompletionMark(
            playerId = playerId,
            timedOut = completion.timedOut,
            releasesForcedAutoPlay = completion.releasesForcedAutoPlay,
            awaits = { current -> pendingDecisionOf(current, playerId) == sent },
        )
    }

    /** 命令送出時玩家正在做的決策，見 [pendingDecisionOf]。 */
    private sealed interface PendingPlayerDecision {
        /**
         * 有決策身分的決策。
         *
         * @property identity 決策身分。
         */
        data class Identified(val identity: PlayerDecisionIdentity) : PendingPlayerDecision

        /**
         * 輪到玩家摸牌。
         *
         * @property matchId 場次。
         * @property roundSerial 局序。
         * @property openingGeneration 開局世代。
         * @property decisionRevision 決策修訂。
         */
        data class AwaitingDraw(val matchId: Uuid, val roundSerial: Int, val openingGeneration: Long, val decisionRevision: Long) : PendingPlayerDecision
    }
}
