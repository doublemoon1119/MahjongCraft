package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDrawAttemptObservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTableTickRecording
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.createRiichiScenarioContext
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DrawCaseWaits] 對一次讀到的內容的判斷。 */
class DrawCaseWaitsTest {
    /** 載入代數、對局、場次、開局與局任一項不同都會說明，相同時沒有不同。 */
    @Test
    fun `a fixture change names what differs`() {
        val fixture = Fixture()
        val key = fixture.key
        assertNull(DrawCaseWaits.fixtureChange(key, fixture.published(fixture.base)))
        assertEquals("The authoritative state was reloaded", DrawCaseWaits.fixtureChange(key, fixture.published(fixture.base, loadGeneration = LOAD + 1)))
        assertEquals("The game is gone", DrawCaseWaits.fixtureChange(key, fixture.published(null)))
        val otherMatch = fixture.base.copy(matchId = Uuid.random())
        assertEquals("The match changed to ${otherMatch.matchId}", DrawCaseWaits.fixtureChange(key, fixture.published(otherMatch)))
        val otherOpening = fixture.base.copy(openingGeneration = fixture.base.openingGeneration + 1)
        assertEquals("The opening changed to ${otherOpening.openingGeneration}", DrawCaseWaits.fixtureChange(key, fixture.published(otherOpening)))
        val nextRound = fixture.round(fixture.base.tableState.roundSerial + 1)
        assertEquals("The round moved on to ${nextRound.tableState.roundSerial}", DrawCaseWaits.fixtureChange(key, fixture.published(nextRound)))
    }

    /** 流局前的選擇對本機玩家開啟時交回它；本機玩家已提交時繼續等。 */
    @Test
    fun `the noten step is ready on the local window and waits once it is submitted`() {
        val fixture = Fixture()
        val window = fixture.decision(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)
        val open = DrawCaseWaits.notenStep(fixture.published(fixture.base.copy(pendingRuleDecision = window)), fixture.key, fixture.local)
        assertEquals(AutotestWaitOutcome.Ready(NotenStep.Window(window.id)), open)

        val submitted = fixture.decision(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, submitted = setOf(fixture.local))
        val waiting = DrawCaseWaits.notenStep(fixture.published(fixture.base.copy(pendingRuleDecision = submitted)), fixture.key, fixture.local)
        assertIs<AutotestWaitOutcome.Pending>(waiting)
    }

    /** 本機玩家可以對捨牌反應時交回反應視窗；已回應時繼續等。 */
    @Test
    fun `the noten step passes on a discard reaction once`() {
        val fixture = Fixture()
        val reaction = PendingReaction(
            discarderId = fixture.actor,
            tileId = Uuid.random(),
            eligiblePlayerIds = setOf(fixture.local),
            ronPlayerIds = emptySet(),
            id = Uuid.random(),
        )
        val eligible = DrawCaseWaits.notenStep(fixture.published(fixture.phase(TurnPhase.AwaitingDiscardReaction(reaction))), fixture.key, fixture.local)
        assertEquals(AutotestWaitOutcome.Ready(NotenStep.Reaction(reaction.id)), eligible)

        val answered = reaction.copy(responses = mapOf(fixture.local to GameAction.Pass))
        val waiting = DrawCaseWaits.notenStep(fixture.published(fixture.phase(TurnPhase.AwaitingDiscardReaction(answered))), fixture.key, fixture.local)
        assertIs<AutotestWaitOutcome.Pending>(waiting)
    }

    /** 這一局結束、本機玩家要做別的決策或別的動作、或場地已不是這一局時失敗，不再等。 */
    @Test
    fun `the noten step fails when it cannot open any more`() {
        val fixture = Fixture()
        val over = fixture.phase(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.notenStep(fixture.published(over), fixture.key, fixture.local))

        val other = fixture.base.copy(pendingRuleDecision = fixture.decision(RuleDecisionTiming.ROUND_END))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.notenStep(fixture.published(other), fixture.key, fixture.local))

        val actorTurn = fixture.phase(TurnPhase.AwaitingDiscard)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.notenStep(fixture.published(actorTurn), fixture.key, fixture.actor))

        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.notenStep(fixture.published(fixture.base, loadGeneration = LOAD + 1), fixture.key, fixture.local))
    }

    /** 沒有要本機玩家做的事時繼續等。 */
    @Test
    fun `the noten step waits while another player acts`() {
        val fixture = Fixture()
        val outcome = DrawCaseWaits.notenStep(fixture.published(fixture.phase(TurnPhase.AwaitingDiscard)), fixture.key, fixture.local)
        assertIs<AutotestWaitOutcome.Pending>(outcome)
    }

    /** 嘗試結束、記下的錯誤、重複或別的演出都讓等待失敗。 */
    @Test
    fun `attempt evidence fails the wait`() {
        val fixture = Fixture()
        val game = fixture.base
        val failures = listOf(
            fixture.observation(closed = true),
            fixture.observation(publicationFailure = IllegalStateException("capture")),
            fixture.observation(bound = fixture.publication(), duplicates = listOf(fixture.publication())),
            fixture.observation(others = listOf(fixture.publication(roundSerial = fixture.key.roundSerial + 1))),
        )
        failures.forEach { observation ->
            assertTrue(DrawCaseWaits.attemptFailure(fixture.sample(game, observation), fixture.key) != null, observation.toString())
        }
        assertNull(DrawCaseWaits.attemptFailure(fixture.sample(game, fixture.observation()), fixture.key))
    }

    /** 同一局以流局以外的方式結束時失敗；以流局結束時要有綁定的演出。 */
    @Test
    fun `a round ending another way or a draw without a binding fails the wait`() {
        val fixture = Fixture()
        val abortive = fixture.phase(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)))
        val withBinding = fixture.observation(bound = fixture.publication())
        assertEquals(
            expected = "The round ended with another conclusion: ${RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)}",
            actual = DrawCaseWaits.attemptFailure(fixture.sample(abortive, withBinding), fixture.key),
        )

        val drawn = fixture.phase(TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet())))
        assertEquals("The draw was committed without scheduling its presentation", DrawCaseWaits.attemptFailure(fixture.sample(drawn, fixture.observation()), fixture.key))
        assertNull(DrawCaseWaits.attemptFailure(fixture.sample(drawn, withBinding), fixture.key))

        val later = fixture.round(fixture.key.roundSerial + 1)
        assertEquals("The draw was committed without scheduling its presentation", DrawCaseWaits.attemptFailure(fixture.sample(later, fixture.observation()), fixture.key))
        assertEquals("The draw was committed without scheduling its presentation", DrawCaseWaits.attemptFailure(fixture.sample(null, fixture.observation()), fixture.key))
    }

    /** 停在閘門上之前依序等綁定、開始與閘門；結果先出現時失敗。 */
    @Test
    fun `parking waits for the binding, the start and the gate`() {
        val fixture = Fixture()
        val game = fixture.base
        val bound = fixture.publication()
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.parked(fixture.sample(game, fixture.observation()), fixture.key))
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.parked(fixture.sample(game, fixture.observation(bound = bound)), fixture.key))
        val started = fixture.observation(bound = bound, started = true)
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.parked(fixture.sample(game, started), fixture.key))
        val held = fixture.sample(game, started, held = listOf(DrawCaseWaits.DRAW_OPERATION))
        assertSame(held, assertIs<AutotestWaitOutcome.Ready<ServerSample>>(DrawCaseWaits.parked(held, fixture.key)).value)

        val finished = fixture.observation(bound = bound, started = true, outcome = ExhaustiveDrawOutcome.Refused)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.parked(fixture.sample(game, finished, held = listOf(DrawCaseWaits.DRAW_OPERATION)), fixture.key))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.parked(fixture.sample(game, fixture.observation(closed = true)), fixture.key))
    }

    /** 放行後有結果而且有紀錄時就緒；沒有紀錄、重新載入、對局消失時失敗；否則繼續等。 */
    @Test
    fun `release waits for the outcome with its recording`() {
        val fixture = Fixture()
        val game = fixture.base
        val bound = fixture.publication()
        val outcome = fixture.observation(bound = bound, started = true, outcome = ExhaustiveDrawOutcome.Refused)
        val recorded = fixture.sample(game, outcome, recording = EMPTY_RECORDING)
        assertSame(recorded, assertIs<AutotestWaitOutcome.Ready<ServerSample>>(DrawCaseWaits.released(recorded, fixture.key)).value)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(game, outcome), fixture.key))

        val running = fixture.observation(bound = bound, started = true)
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.released(fixture.sample(game, running), fixture.key))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(game, running, loadGeneration = LOAD + 1), fixture.key))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(game.copy(matchId = Uuid.random()), running), fixture.key))
        val abortive = fixture.phase(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(abortive, running), fixture.key))
    }

    /** 兩個等待都先看嘗試是否已不可能：其他結束方式與沒有綁定的流局，即使其餘條件已成立也失敗。 */
    @Test
    fun `both draw waits check the attempt first`() {
        val fixture = Fixture()
        val abortive = fixture.phase(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)))
        val parkedObservation = fixture.observation(bound = fixture.publication(), started = true)
        val atGate = listOf(DrawCaseWaits.DRAW_OPERATION)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.parked(fixture.sample(abortive, parkedObservation, held = atGate), fixture.key))
        val withOutcome = fixture.observation(bound = fixture.publication(), started = true, outcome = ExhaustiveDrawOutcome.Refused)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(abortive, withOutcome, recording = EMPTY_RECORDING), fixture.key))

        val drawn = fixture.phase(TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet())))
        val unboundWithOutcome = fixture.observation(started = true, outcome = ExhaustiveDrawOutcome.Refused)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.parked(fixture.sample(drawn, fixture.observation(started = true), held = atGate), fixture.key))
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(drawn, unboundWithOutcome, recording = EMPTY_RECORDING), fixture.key))
    }

    /** 放行後的結果優先：有結果與紀錄時，即使已重新載入或換局也就緒；綁定後同一場進入下一局時繼續等，換開局時失敗。 */
    @Test
    fun `release takes the outcome first and follows the bound match`() {
        val fixture = Fixture()
        val bound = fixture.publication()
        val outcome = fixture.observation(bound = bound, started = true, outcome = ExhaustiveDrawOutcome.Refused)
        assertIs<AutotestWaitOutcome.Ready<ServerSample>>(DrawCaseWaits.released(fixture.sample(fixture.base, outcome, loadGeneration = LOAD + 1, recording = EMPTY_RECORDING), fixture.key))
        val later = fixture.round(fixture.key.roundSerial + 1)
        assertIs<AutotestWaitOutcome.Ready<ServerSample>>(DrawCaseWaits.released(fixture.sample(later, outcome, recording = EMPTY_RECORDING), fixture.key))

        val running = fixture.observation(bound = bound, started = true)
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.released(fixture.sample(later, running), fixture.key))
        val otherOpening = fixture.base.copy(openingGeneration = fixture.base.openingGeneration + 1)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.released(fixture.sample(otherOpening, running), fixture.key))
    }

    /** 不在反應資格內的本機玩家不回應捨牌反應，繼續等。 */
    @Test
    fun `the noten step ignores a reaction the local player is not eligible for`() {
        val fixture = Fixture()
        val reaction = PendingReaction(
            discarderId = fixture.actor,
            tileId = Uuid.random(),
            eligiblePlayerIds = emptySet(),
            ronPlayerIds = emptySet(),
            id = Uuid.random(),
        )
        val outcome = DrawCaseWaits.notenStep(fixture.published(fixture.phase(TurnPhase.AwaitingDiscardReaction(reaction))), fixture.key, fixture.local)
        assertIs<AutotestWaitOutcome.Pending>(outcome)
    }

    /** 本局結算的確認：等本機玩家時就緒，不等本機玩家、別的決策、局不再結束、換局或換場時失敗，還沒開啟時繼續等。 */
    @Test
    fun `the round end confirmation opens only for the local player`() {
        val fixture = Fixture()
        val over = fixture.phase(TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet())))
        val confirmation = fixture.decision(RuleDecisionTiming.ROUND_END)
        assertEquals(
            expected = AutotestWaitOutcome.Ready(confirmation.id),
            actual = DrawCaseWaits.roundEndConfirmation(fixture.published(over.copy(pendingRuleDecision = confirmation)), fixture.key, fixture.local),
        )
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.roundEndConfirmation(fixture.published(over), fixture.key, fixture.local))

        val others = fixture.decision(RuleDecisionTiming.ROUND_END, players = setOf(fixture.actor))
        val failures = listOf(
            fixture.published(over.copy(pendingRuleDecision = others)),
            fixture.published(over.copy(pendingRuleDecision = fixture.decision(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW))),
            fixture.published(fixture.phase(TurnPhase.AwaitingDiscard)),
            fixture.published(fixture.round(fixture.key.roundSerial + 1)),
            fixture.published(over.copy(matchId = Uuid.random())),
            fixture.published(over, loadGeneration = LOAD + 1),
            fixture.published(null),
        )
        failures.forEach { published ->
            assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.roundEndConfirmation(published, fixture.key, fixture.local), published.toString())
        }
    }

    /** 確認之後：下一局或整場正常結束時就緒；沒留結果就消失、換場、重新載入或同一局又要本機玩家操作時失敗。 */
    @Test
    fun `the continuation accepts the next round or the normal end only`() {
        val fixture = Fixture()
        val nextRound = fixture.round(fixture.key.roundSerial + 1)
        assertIs<AutotestWaitOutcome.Ready<String>>(DrawCaseWaits.continuation(fixture.published(nextRound), fixture.key, fixture.local))
        val room = fixture.room(lastMatchId = fixture.key.matchId, withResult = true)
        assertIs<AutotestWaitOutcome.Ready<String>>(DrawCaseWaits.continuation(fixture.published(null, room = room), fixture.key, fixture.local))
        assertIs<AutotestWaitOutcome.Pending>(DrawCaseWaits.continuation(fixture.published(fixture.phase(TurnPhase.AwaitingDiscard)), fixture.key, fixture.local))

        val failures = listOf(
            fixture.published(null, room = fixture.room(lastMatchId = fixture.key.matchId, withResult = false)),
            fixture.published(null),
            fixture.published(fixture.base.copy(matchId = Uuid.random())),
            fixture.published(nextRound, loadGeneration = LOAD + 1),
        )
        failures.forEach { published ->
            assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.continuation(published, fixture.key, fixture.local), published.toString())
        }
        val localTurn = fixture.phase(TurnPhase.AwaitingDiscard)
        assertIs<AutotestWaitOutcome.Failed>(DrawCaseWaits.continuation(fixture.published(localTurn), fixture.key, fixture.actor))
    }

    /** 結束嘗試時，提早結束、記下的錯誤、重複、別的演出或改變的結果都會說明；相符時沒有不符。 */
    @Test
    fun `seal evidence names every mismatch`() {
        val fixture = Fixture()
        val outcome = ExhaustiveDrawOutcome.Refused
        val bound = fixture.publication()
        val mismatches = listOf(
            fixture.observation(closed = true, bound = bound, outcome = outcome),
            fixture.observation(bound = bound, publicationFailure = IllegalStateException("capture"), outcome = outcome),
            fixture.observation(bound = bound, duplicates = listOf(fixture.publication()), outcome = outcome),
            fixture.observation(bound = bound, others = listOf(fixture.publication(roundSerial = 9)), outcome = outcome),
            fixture.observation(bound = bound, outcome = ExhaustiveDrawOutcome.NotStarted),
        )
        mismatches.forEach { observation -> assertTrue(DrawCaseWaits.sealEvidence(observation, outcome) != null, observation.toString()) }
        assertNull(DrawCaseWaits.sealEvidence(fixture.observation(bound = bound, outcome = outcome), outcome))
    }

    /** 測試用的對局與讀取內容。 */
    private class Fixture {
        /** 情境建立的對局。 */
        val base: Game = createRiichiScenarioContext().currentGame

        /** 目前輪到的玩家。 */
        val actor: Uuid = base.tableState.currentPlayer.id

        /** 本機玩家：不是目前輪到的玩家，輪到別人時沒有要做的事。 */
        val local: Uuid = base.tableState.players.first { it.id != actor }.id

        /** 載入的那一局。 */
        val key = DebugDrawAttemptKey(
            tableId = base.id,
            loadGeneration = LOAD,
            matchId = base.matchId,
            openingGeneration = base.openingGeneration,
            roundSerial = base.tableState.roundSerial,
        )

        fun phase(phase: TurnPhase): Game = base.copy(tableState = base.tableState.copy(turnPhase = phase))

        fun round(roundSerial: Int): Game = base.copy(tableState = base.tableState.copy(roundSerial = roundSerial))

        fun decision(timing: RuleDecisionTiming, players: Set<Uuid> = setOf(local), submitted: Set<Uuid> = emptySet()) = PendingRuleDecision(
            id = Uuid.random(),
            timing = timing,
            step = RuleDecisionStep(stepId = "mahjongcraft:test", stepIndex = 0, inputSpecsByPlayerId = players.associateWith { RuleDecisionInputSpec.Confirmation }),
            submissionsByPlayerId = submitted.associateWith { RuleDecisionSubmission.Confirmed },
        )

        fun room(lastMatchId: Uuid, withResult: Boolean) = Room(
            id = base.id,
            hostId = local,
            gameConfig = GameConfig(ruleConfig = base.tableState.config, flowConfig = base.flowConfig),
            lastMatchId = lastMatchId,
            lastMatchResult = if (withResult) MatchResult(matchId = lastMatchId, players = emptyList()) else null,
        )

        fun published(game: Game?, loadGeneration: Long = LOAD, room: Room? = null) = PublishedAuthoritativeState(
            loadGeneration = loadGeneration,
            snapshot = AuthoritativeStateSnapshot(
                rooms = listOfNotNull(room).associateBy { it.id },
                games = listOfNotNull(game).associateBy { it.id },
            ),
            arrivalSequences = emptyMap(),
        )

        fun publication(roundSerial: Int = key.roundSerial) = ExhaustiveDrawPublication(
            tableId = key.tableId,
            matchId = key.matchId,
            openingGeneration = key.openingGeneration,
            roundSerial = roundSerial,
            loadGeneration = key.loadGeneration,
        )

        fun observation(
            closed: Boolean = false,
            bound: ExhaustiveDrawPublication? = null,
            duplicates: List<ExhaustiveDrawPublication> = emptyList(),
            others: List<ExhaustiveDrawPublication> = emptyList(),
            publicationFailure: Throwable? = null,
            started: Boolean = false,
            outcome: ExhaustiveDrawOutcome? = null,
        ) = DebugDrawAttemptObservation(
            closed = closed,
            bound = bound,
            duplicates = duplicates,
            others = others,
            publicationFailure = publicationFailure,
            started = started,
            captureSuppressed = false,
            preparations = 0,
            preparationFaultFired = false,
            bodyEndPendingOperations = null,
            outcome = outcome,
        )

        fun sample(
            game: Game?,
            observation: DebugDrawAttemptObservation,
            held: List<String> = emptyList(),
            loadGeneration: Long = LOAD,
            recording: DebugTableTickRecording? = null,
        ) = ServerSample(
            loadGeneration = loadGeneration,
            game = game,
            observation = observation,
            heldOperations = held,
            pendingOperations = emptyList(),
            recording = recording,
        )
    }

    private companion object {
        /** 測試使用的載入代數。 */
        const val LOAD = 3L

        /** 沒有任何內容的紀錄。 */
        val EMPTY_RECORDING = DebugTableTickRecording(
            lastSampleAt = null,
            samples = emptyList(),
            tiles = emptyMap(),
            overlays = emptyMap(),
            entities = emptyList(),
            games = emptyList(),
        )
    }
}
