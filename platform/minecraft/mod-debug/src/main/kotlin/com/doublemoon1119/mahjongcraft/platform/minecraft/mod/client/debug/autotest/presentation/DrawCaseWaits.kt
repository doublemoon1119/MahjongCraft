package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation.AutotestDrawPresentationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptObservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecording
import kotlin.uuid.Uuid

/**
 * 流局演出案例的等待，對一次讀到的內容做的判斷。讀取、等待與記錄檢查由 [AutotestDrawPresentationStep] 進行。
 *
 * - 每個判斷只看傳入的內容，同一份內容永遠得到同一個結果。
 * - 條件已不可能成立時回傳失敗並說明原因，不會繼續等。
 */
internal object DrawCaseWaits {
    /** 流局演出在等待點與忙碌標記上的操作名稱。 */
    const val DRAW_OPERATION = "publishExhaustiveDrawSettlement"

    /**
     * 場地與載入的那一局有什麼不同，會讓案例不可能完成。
     *
     * @param key 載入的那一局。
     * @param published 要判斷的發布狀態。
     * @return 不同之處。仍是這次載入的同一場、同一開局、同一局時為 null。
     */
    fun fixtureChange(key: DebugDrawAttemptKey, published: PublishedAuthoritativeState): String? {
        val game = published.snapshot.games[key.tableId]
        return when {
            published.loadGeneration != key.loadGeneration -> "The authoritative state was reloaded"
            game == null -> "The game is gone"
            game.matchId != key.matchId -> "The match changed to ${game.matchId}"
            game.openingGeneration != key.openingGeneration -> "The opening changed to ${game.openingGeneration}"
            game.tableState.roundSerial != key.roundSerial -> "The round moved on to ${game.tableState.roundSerial}"
            else -> null
        }
    }

    /**
     * 等流局前公開聽牌或宣告不聽的選擇時，這一份狀態是什麼情況。
     *
     * - 選擇對本機玩家開啟時就緒，交回選擇。本機玩家可以對捨牌反應時也就緒，交回反應視窗，由呼叫端略過。
     * - 場地不是這一局、這一局已結束、本機玩家要做別的決策或別的動作時失敗。案例只會略過捨牌反應，決策計時也停住了，
     *   這些情況不會自己過去。
     *
     * @param published 發布的狀態。
     * @param key 這一局。
     * @param playerId 本機玩家。
     * @return 判斷結果。
     */
    fun notenStep(published: PublishedAuthoritativeState, key: DebugDrawAttemptKey, playerId: Uuid): AutotestWaitOutcome<NotenStep> {
        fixtureChange(key, published)?.let { return AutotestWaitOutcome.Failed(it) }
        val game = checkNotNull(published.snapshot.games[key.tableId]) { "fixtureChange accepted a venue without a game" }
        val decision = game.pendingRuleDecision
        val phase = game.tableState.turnPhase
        val outstanding = outstandingDecision(game, playerId)
        return when {
            phase is TurnPhase.RoundOver -> AutotestWaitOutcome.Failed("The round ended without the noten declaration: ${phase.conclusion}")
            outstanding && decision?.timing == RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW -> AutotestWaitOutcome.Ready(NotenStep.Window(decision.id))
            outstanding -> AutotestWaitOutcome.Failed("Another rule decision opened for the local player: ${decision?.timing}")

            phase is TurnPhase.AwaitingDiscardReaction && playerId in phase.reaction.eligiblePlayerIds && playerId !in phase.reaction.responses ->
                AutotestWaitOutcome.Ready(NotenStep.Reaction(phase.reaction.id))

            hasLocalAction(game, playerId) -> AutotestWaitOutcome.Failed("The game waits for a local player action the case does not take at $phase")
            else -> AutotestWaitOutcome.Pending("The turn is at $phase")
        }
    }

    /**
     * 等待的流局演出已不可能出現的原因。
     *
     * - 嘗試已結束或被清掉（例如牌桌的對局結束）。
     * - 這一局以流局以外的方式結束。
     * - 記下了建立演出之前的例外、身分相同的第二次演出，或身分不同的演出。
     * - 流局已提交（場地是這一局、已以流局結束，或已離開這一局），但沒有綁定任何演出。
     *
     * @param sample 讀到的內容。
     * @param key 等待的流局。
     * @return 原因。還可能等到時為 null。
     */
    fun attemptFailure(sample: ServerSample, key: DebugDrawAttemptKey): String? {
        val observation = sample.observation
        val game = sample.game
        val sameRound = game != null &&
            game.matchId == key.matchId &&
            game.openingGeneration == key.openingGeneration &&
            game.tableState.roundSerial == key.roundSerial
        val conclusion = (game?.tableState?.turnPhase as? TurnPhase.RoundOver)?.conclusion
        val committed = !sameRound || conclusion is RoundConclusion.ExhaustiveDraw
        return when {
            observation.closed -> "The attempt was closed: the table's match ended or the case was cleaned up"
            sameRound && conclusion != null && conclusion !is RoundConclusion.ExhaustiveDraw -> "The round ended with another conclusion: $conclusion"
            observation.publicationFailure != null -> "Scheduling the draw presentation failed: ${observation.publicationFailure}"
            observation.duplicates.isNotEmpty() -> "The same draw was scheduled ${observation.duplicates.size + 1} times"
            observation.others.isNotEmpty() -> "Another draw presentation was scheduled on the table: ${observation.others.map { "${it.matchId}/${it.roundSerial}" }}"
            observation.bound == null && committed -> "The draw was committed without scheduling its presentation"
            else -> null
        }
    }

    /**
     * 送出選擇之後，等綁定的流局演出停在閘門上。
     *
     * @param sample 讀到的內容。
     * @param key 等待的流局。
     * @return 停在閘門上時就緒，交回 [sample]。
     */
    fun parked(sample: ServerSample, key: DebugDrawAttemptKey): AutotestWaitOutcome<ServerSample> {
        attemptFailure(sample, key)?.let { return AutotestWaitOutcome.Failed(it) }
        val observation = sample.observation
        return when {
            observation.outcome != null -> AutotestWaitOutcome.Failed("The draw presentation finished before it waited at the gate: ${observation.outcome}")
            observation.bound == null -> AutotestWaitOutcome.Pending("No draw presentation is bound yet")
            !observation.started -> AutotestWaitOutcome.Pending("The bound draw presentation has not started")
            DRAW_OPERATION !in sample.heldOperations -> AutotestWaitOutcome.Pending("The gate holds ${sample.heldOperations}")
            else -> AutotestWaitOutcome.Ready(sample)
        }
    }

    /**
     * 放開閘門之後，等綁定的流局演出的結果。有結果時，同一個工作中取樣的紀錄必須存在。
     *
     * @param sample 讀到的內容，取樣時要求在有結果時取樣牌桌。
     * @param key 等待的流局。
     * @return 有結果時就緒，交回 [sample]。
     */
    fun released(sample: ServerSample, key: DebugDrawAttemptKey): AutotestWaitOutcome<ServerSample> {
        attemptFailure(sample, key)?.let { return AutotestWaitOutcome.Failed(it) }
        val game = sample.game
        return when {
            sample.observation.outcome != null -> {
                if (sample.recording != null) AutotestWaitOutcome.Ready(sample) else AutotestWaitOutcome.Failed("The table is no longer recorded")
            }

            sample.loadGeneration != key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded before the outcome")
            game == null || game.matchId != key.matchId || game.openingGeneration != key.openingGeneration ->
                AutotestWaitOutcome.Failed("The fixture's match is gone before the outcome")

            else -> AutotestWaitOutcome.Pending("The bound draw presentation has no outcome yet")
        }
    }

    /**
     * 本局結算後，等本局結算的確認對本機玩家開啟。局不再是結束狀態、確認開啟卻不等本機玩家、或開啟了別的決策，都以失敗結束。
     *
     * @param published 發布的狀態。
     * @param key 流局的那一局。
     * @param playerId 本機玩家。
     * @return 開啟時就緒，交回確認的識別碼。
     */
    fun roundEndConfirmation(published: PublishedAuthoritativeState, key: DebugDrawAttemptKey, playerId: Uuid): AutotestWaitOutcome<Uuid> {
        val game = published.snapshot.games[key.tableId]
        val decision = game?.pendingRuleDecision
        return when {
            published.loadGeneration != key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded")
            game == null || game.matchId != key.matchId || game.openingGeneration != key.openingGeneration ->
                AutotestWaitOutcome.Failed("The match is gone or replaced")

            game.tableState.roundSerial != key.roundSerial -> AutotestWaitOutcome.Failed("The round moved on to ${game.tableState.roundSerial} without the confirmation")
            game.tableState.turnPhase !is TurnPhase.RoundOver -> AutotestWaitOutcome.Failed("The round is no longer over: ${game.tableState.turnPhase}")
            outstandingDecision(game, playerId) && decision?.timing == RuleDecisionTiming.ROUND_END -> AutotestWaitOutcome.Ready(decision.id)
            decision?.timing == RuleDecisionTiming.ROUND_END -> AutotestWaitOutcome.Failed("The round end confirmation does not wait for the local player")
            decision != null -> AutotestWaitOutcome.Failed("Another rule decision opened instead: ${decision.timing}")
            else -> AutotestWaitOutcome.Pending("No round end confirmation yet")
        }
    }

    /**
     * 確認本局結算之後，等同一場進入下一局，或整場正常結束、回到房間（房間記下這一場的結果）。對局、房間與載入代數從同一份
     * 發布的狀態讀，整場結束時對局與房間同時換上。
     *
     * - 對局沒有留下這一場的結果就消失、場地換成另一場、權威狀態重新載入，或同一局又要本機玩家回應，都以失敗結束。
     *
     * @param published 發布的狀態。
     * @param key 流局的那一局。
     * @param playerId 本機玩家。
     * @return 進入下一局或正常結束時就緒，交回說明。
     */
    fun continuation(published: PublishedAuthoritativeState, key: DebugDrawAttemptKey, playerId: Uuid): AutotestWaitOutcome<String> {
        val game = published.snapshot.games[key.tableId]
        val lastResult = published.snapshot.rooms[key.tableId]?.lastMatchResult?.matchId
        return when {
            published.loadGeneration != key.loadGeneration -> AutotestWaitOutcome.Failed("The authoritative state was reloaded")
            game?.matchId == key.matchId && game.tableState.roundSerial > key.roundSerial -> AutotestWaitOutcome.Ready("next round ${game.tableState.roundSerial}")
            game == null && lastResult == key.matchId -> AutotestWaitOutcome.Ready("match ended normally, back in the room")
            game == null -> AutotestWaitOutcome.Failed("The game is gone without its normal end result")
            game.matchId != key.matchId -> AutotestWaitOutcome.Failed("The table holds another match ${game.matchId}")
            hasLocalAction(game, playerId) -> AutotestWaitOutcome.Failed("The round waits for another local player decision after the confirmation")
            else -> AutotestWaitOutcome.Pending("The match has not moved on yet")
        }
    }

    /**
     * 結束嘗試時的觀察有什麼不符：嘗試提早結束、排入其他流局演出，或結果與放行後讀到的不同。
     *
     * @param observation 結束當下的觀察。
     * @param settledOutcome 放行後讀到的結果。
     * @return 不符之處。都相符時為 null。
     */
    fun sealEvidence(observation: DebugDrawAttemptObservation, settledOutcome: ExhaustiveDrawOutcome): String? = when {
        observation.closed -> "The attempt was closed before the seal"
        observation.publicationFailure != null -> "Scheduling a draw presentation failed: ${observation.publicationFailure}"
        observation.duplicates.isNotEmpty() -> "The same draw was scheduled ${observation.duplicates.size + 1} times"
        observation.others.isNotEmpty() -> "Another draw presentation was scheduled: ${observation.others.map { "${it.matchId}/${it.roundSerial}" }}"
        observation.outcome != settledOutcome -> "The outcome changed to ${observation.outcome}"
        else -> null
    }

    /**
     * 開著的規則決策是否在等本機玩家。
     *
     * @param game 對局。
     * @param playerId 本機玩家。
     * @return 本機玩家要輸入而且還沒完成時為 true。
     */
    private fun outstandingDecision(game: Game, playerId: Uuid): Boolean {
        val decision = game.pendingRuleDecision ?: return false
        return playerId in decision.inputSpecsByPlayerId && playerId !in decision.completedPlayerIds
    }

    /**
     * 對局是否在等本機玩家做任何操作。
     *
     * @param game 對局。
     * @param playerId 本機玩家。
     * @return 在等時為 true。
     */
    private fun hasLocalAction(game: Game, playerId: Uuid): Boolean = game.playerDecisionIdentity(playerId, PlayerActionContextResolver()) != null
}

/** 等流局前的選擇時遇到的狀況。 */
internal sealed interface NotenStep {
    /**
     * 選擇開啟。
     *
     * @property windowId 選擇的識別碼。
     */
    data class Window(val windowId: Uuid) : NotenStep

    /**
     * 本機玩家可以對捨牌反應。
     *
     * @property reactionId 反應視窗。
     */
    data class Reaction(val reactionId: Uuid) : NotenStep
}

/**
 * 伺服器在同一個工作中讀到的對局與嘗試。
 *
 * @property loadGeneration 權威狀態的載入代數。
 * @property game 場地目前的對局。
 * @property observation 嘗試的觀察。
 * @property heldOperations 閘門上停住的工作名稱。
 * @property pendingOperations 牌桌尚未完成的忙碌標記。
 * @property recording 嘗試已有結果、而且要求取樣時，這個工作中取樣一次後牌桌到這次取樣為止的紀錄。其他時候為 null。
 */
internal class ServerSample(
    val loadGeneration: Long,
    val game: Game?,
    val observation: DebugDrawAttemptObservation,
    val heldOperations: List<String>,
    val pendingOperations: List<String>,
    val recording: DebugTableTickRecording?,
)
