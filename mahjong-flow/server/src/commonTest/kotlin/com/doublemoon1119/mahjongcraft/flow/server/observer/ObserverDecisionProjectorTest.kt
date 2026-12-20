package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證決策元件只交給計時器仍對應對局目前決策的在場真人，並在提示失敗時只降級提示。 */
class ObserverDecisionProjectorTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 東家，正在做決策。 */
    private val hostId = Uuid.random()

    /** 南家。 */
    private val secondId = Uuid.random()

    /** 正在計時等東家出牌的對局。 */
    private val game = timedGame(venueId, hostId, secondId)

    /** 產生提示時拋出的失敗。`null` 時正常產生。 */
    private var promptFailure: Throwable? = null

    /** 降級通知。 */
    private val degraded = mutableListOf<Throwable>()

    /** 受測的投影。 */
    private val projector = ObserverDecisionProjector(
        authorityResolver = GameDecisionAuthorityResolver(),
        promptProjector = { _, _, _ -> promptFailure?.let { throw it } ?: TestDecisionPrompt },
        failurePolicy = ExtensionFailurePolicy.Default,
        failureListener = { _, _, failure -> degraded += failure },
    )

    @Test
    fun `a seated player's timer for the current decision is active`() {
        val timer = activeTimer(game, hostId, loadGeneration = 3L)

        assertEquals(DecisionResolution.Active(timer), projector.resolve(game, hostId, mapOf(hostId to timer), loadGeneration = 3L, held = null))
    }

    @Test
    fun `a timer from another load generation is ignored`() {
        val timer = activeTimer(game, hostId, loadGeneration = 3L)

        assertEquals(DecisionResolution.None, projector.resolve(game, hostId, mapOf(hostId to timer), loadGeneration = 4L, held = timer.decision))
    }

    @Test
    fun `observers who are not seated or have no timer get none`() {
        val timers = mapOf(hostId to activeTimer(game, hostId, loadGeneration = 0L))

        assertEquals(DecisionResolution.None, projector.resolve(game, Uuid.random(), timers, loadGeneration = 0L, held = null))
        assertEquals(DecisionResolution.None, projector.resolve(null, hostId, timers, loadGeneration = 0L, held = null))
        assertEquals(DecisionResolution.None, projector.resolve(game, secondId, timers, loadGeneration = 0L, held = null))
        assertEquals(DecisionResolution.None, projector.resolve(game.copy(isMatchOver = true), hostId, timers, loadGeneration = 0L, held = null))
    }

    @Test
    fun `a timer for another decision of the same opening is unsettled only while the client holds it`() {
        val current = activeTimer(game, hostId, loadGeneration = 0L)
        val earlier = current.copy(decision = current.decision.copy(occasionId = Uuid.random()))
        val timers = mapOf(hostId to earlier)

        assertEquals(DecisionResolution.Unsettled, projector.resolve(game, hostId, timers, loadGeneration = 0L, held = earlier.decision))
        assertEquals(DecisionResolution.None, projector.resolve(game, hostId, timers, loadGeneration = 0L, held = null))
        assertEquals(DecisionResolution.None, projector.resolve(game, hostId, timers, loadGeneration = 0L, held = current.decision))
    }

    @Test
    fun `a timer of another round is not unsettled even while the client holds it`() {
        val current = activeTimer(game, hostId, loadGeneration = 0L)
        val previousRound = current.copy(decision = current.decision.copy(roundSerial = current.decision.roundSerial - 1, occasionId = Uuid.random()))

        val resolution = projector.resolve(game, hostId, mapOf(hostId to previousRound), loadGeneration = 0L, held = previousRound.decision)

        assertEquals(DecisionResolution.None, resolution)
    }

    @Test
    fun `a failed prompt is dropped and reported`() {
        val decision = activeTimer(game, hostId, loadGeneration = 0L).decision
        val failure = IllegalStateException("prompt")
        promptFailure = failure

        assertNull(projector.prompt(game, hostId, decision))
        assertEquals(listOf<Throwable>(failure), degraded)
    }

    @Test
    fun `a prompt failure that cannot be isolated is rethrown`() {
        val decision = activeTimer(game, hostId, loadGeneration = 0L).decision
        promptFailure = AssertionError("fatal")

        assertFailsWith<AssertionError> { projector.prompt(game, hostId, decision) }
        assertEquals(emptyList(), degraded)
    }
}
