package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.VenueDecisionTimers
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證複製器依計時樣本送出決策元件：剩餘時間在送出時計算、內容不變不重送、確認不成立時保留到下一輪。 */
class ObserverViewReplicatorDecisionTest {
    /** 場地。 */
    private val venueId = Uuid.random()

    /** 東家，正在做決策。 */
    private val hostId = Uuid.random()

    /** 南家。 */
    private val secondId = Uuid.random()

    /** 正在計時等東家出牌的對局。 */
    private val game = timedGame(venueId, hostId, secondId)

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 收件範圍。 */
    private val audience = FakeAudience()

    /** 送出器。 */
    private val sender = RecordingViewSender()

    /** 計時樣本。 */
    private val timers = TestTimerSource()

    /** 計算剩餘時間的時間來源。 */
    private val clock = TestMonotonicClock()

    /** 受測的複製器。 */
    private val replicator = testReplicator(store, CountingProjector(defaultProjector()), audience, sender, timers, clock)

    /** 建立連線並完成初始化。 */
    private suspend fun initialized(observerId: Uuid): TestConnection {
        val connection = audience.connect(observerId)
        replicator.requestInitialization(connection)
        replicator.replicate()
        return connection
    }

    /**
     * 發布場地的計時器。
     *
     * @param version 場地計時器的版本。
     * @param timer 東家的計時器。`null` 時沒有計時器。
     */
    private fun publishTimer(version: Long, timer: ActiveDecisionTimer?) {
        val venueTimers = VenueDecisionTimers(version, if (timer == null) emptyMap() else mapOf(hostId to timer))
        timers.samples.value = DecisionTimerSamples(clearGeneration = 0L, venues = mapOf(venueId to venueTimers), removedVersions = emptyMap(), absentVersion = 0L)
    }

    /** 東家在目前載入代數的計時器。 */
    private fun hostTimer(startedAt: Duration = Duration.ZERO) = activeTimer(game, hostId, store.published.value.loadGeneration, startedAt)

    /** 送給 [connection] 的決策元件。 */
    private fun decisionsTo(connection: TestConnection): List<ObserverDecisionDelivery> = sender.decisions.filter { it.connection === connection }.map { it.decision }

    @Test
    fun `a seated player receives the decision with the time left when it is sent`() = runTest {
        store.putGame(game)
        val timer = hostTimer()
        publishTimer(version = 1L, timer = timer)
        clock.now = 3.seconds

        val connection = initialized(hostId)

        val sent = sender.decisions.single()
        assertEquals(TestVenueSource(venueId), sent.source)
        assertEquals(ObserverDecisionDelivery.Active(timer.decision.phase, timer.timer.statusAt(3.seconds), TestDecisionPrompt), sent.decision)
        assertTrue(sent.connection === connection)
    }

    @Test
    fun `spectators and the waiting player receive no decision`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val spectatorId = Uuid.random()
        audience.track(venueId, spectatorId)

        val spectator = initialized(spectatorId)
        val second = initialized(secondId)

        assertEquals(emptyList(), decisionsTo(spectator))
        assertEquals(emptyList(), decisionsTo(second))
    }

    @Test
    fun `an unchanged decision is not sent again`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        initialized(hostId)

        clock.now = 4.seconds
        replicator.replicate()
        publishTimer(version = 1L, timer = hostTimer())
        replicator.replicate()

        assertEquals(1, sender.decisions.size)
    }

    @Test
    fun `a stopped timer clears the decision once`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)

        publishTimer(version = 2L, timer = null)
        replicator.replicate()
        replicator.replicate()

        assertEquals(ObserverDecisionDelivery.None, decisionsTo(connection).drop(1).single())
    }

    @Test
    fun `a correction resends the held decision with the current time`() = runTest {
        store.putGame(game)
        val timer = hostTimer()
        publishTimer(version = 1L, timer = timer)
        val connection = initialized(hostId)

        clock.now = 5.seconds
        replicator.synchronize(venueId, correctDecision = true)
        clock.now = 6.seconds
        replicator.correctAll()
        replicator.synchronize(venueId, correctDecision = false)

        val corrections = decisionsTo(connection).drop(1).map { assertIs<ObserverDecisionDelivery.Active>(it).remaining }
        assertEquals(listOf(timer.timer.statusAt(5.seconds), timer.timer.statusAt(6.seconds)), corrections)
    }

    @Test
    fun `a decision whose venue source cannot be captured is sent on the next round`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        sender.sourceFor = { null }
        val connection = initialized(hostId)
        assertEquals(emptyList(), decisionsTo(connection))

        sender.sourceFor = { TestVenueSource(it) }
        replicator.replicate()

        assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).single())
    }

    @Test
    fun `a rejected decision is sent again on the next round`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        sender.acceptDecision = { _, _ -> false }
        val connection = initialized(hostId)

        sender.acceptDecision = { _, _ -> true }
        replicator.replicate()

        assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).single())
    }

    /**
     * 對局已在等下一個決策、計時器還沒換上時，一般同步不送；校正重送客戶端持有的同一個決策與提示，剩餘時間依它目前的計時器算出，
     * 例如暫停後換成的計時器。新的計時器換上後照常送新的決策。
     */
    @Test
    fun `a correction during a timer handoff resends the held decision with its current timer`() = runTest {
        store.putGame(game)
        val timer = hostTimer()
        publishTimer(version = 1L, timer = timer)
        val connection = initialized(hostId)
        // 決策修訂由儲存端依內容指定，桌況真的改變才會成為下一個決策。
        val players = game.tableState.players
        store.putGame(game.copy(tableState = game.tableState.copy(players = players.map { if (it.id == hostId) it.copy(score = it.score + 1000) else it })))
        assertNotEquals(timer.decision, activeTimer(checkNotNull(store.published.value.snapshot.games[venueId]), hostId, timer.loadGeneration).decision)
        replicator.replicate()
        assertEquals(1, decisionsTo(connection).size, "A handoff sends nothing new")

        val paused = timer.copy(timer = timer.timer.copy(startedAt = 2.seconds))
        publishTimer(version = 2L, timer = paused)
        clock.now = 5.seconds
        replicator.correctAll()
        replicator.replicate()

        val held = assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).drop(1).single())
        assertEquals(ObserverDecisionDelivery.Active(timer.decision.phase, paused.timer.statusAt(5.seconds), TestDecisionPrompt), held)
        val published = checkNotNull(store.published.value.snapshot.games[venueId])
        val replacement = activeTimer(published, hostId, store.published.value.loadGeneration, startedAt = 5.seconds)
        publishTimer(version = 3L, timer = replacement)
        replicator.replicate()
        assertEquals(replacement.timer.statusAt(5.seconds), assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).last()).remaining)
    }

    @Test
    fun `a timer handed over between projection and sending blocks the stale decision`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val restarted = hostTimer(startedAt = 2.seconds)
        sender.sourceFor = { id ->
            sender.sourceFor = { TestVenueSource(it) }
            publishTimer(version = 2L, timer = restarted)
            TestVenueSource(id)
        }
        clock.now = 3.seconds
        val connection = initialized(hostId)
        assertEquals(emptyList(), decisionsTo(connection))

        replicator.replicate()

        val active = assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).single())
        assertEquals(restarted.timer.statusAt(3.seconds), active.remaining)
    }

    @Test
    fun `a reinitialized connection receives the held decision again`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)

        replicator.requestInitialization(connection)
        replicator.replicate()

        assertEquals(2, decisionsTo(connection).count { it is ObserverDecisionDelivery.Active })
    }

    @Test
    fun `a decision that keeps failing to send does not hold back another venue's invalidation`() = runTest {
        val otherVenueId = Uuid.random()
        store.putGame(game)
        store.putRoom(otherVenueId, testRoom(otherVenueId, hostId))
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        sender.failingDecisionVenueIds += venueId
        publishTimer(version = 2L, timer = hostTimer(startedAt = 2.seconds))
        store.putRoom(otherVenueId, null)

        replicator.requestVenueInvalidation(otherVenueId, capturedConnections = setOf(connection), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        assertFailsWith<IllegalStateException> { replicator.replicate() }

        assertEquals(listOf(connection to otherVenueId), sender.invalidations.map { it.first as TestConnection to it.second })
    }

    @Test
    fun `a decision that fails to send does not drop another venue's interaction reply`() = runTest {
        val otherVenueId = Uuid.random()
        store.putGame(game)
        store.putRoom(otherVenueId, testRoom(otherVenueId, hostId))
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        publishTimer(version = 2L, timer = hostTimer(startedAt = 2.seconds))
        sender.onNextDecision = { throw IllegalStateException("decision") }
        var replies = 0
        replicator.requestInteraction(
            connection = connection,
            venueId = otherVenueId,
            reply = testReply { _, _, _ ->
                replies++
                ObserverInteractionReply.Result.DELIVERED
            },
        )

        assertFailsWith<IllegalStateException> { replicator.replicate() }

        assertEquals(1, replies)
    }

    @Test
    fun `a decision that fails to send while synchronizing a venue is left to the next round`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        publishTimer(version = 2L, timer = hostTimer(startedAt = 2.seconds))
        sender.onNextDecision = { throw IllegalStateException("decision") }

        replicator.synchronize(venueId, correctDecision = false)
        replicator.replicate()

        assertEquals(2, decisionsTo(connection).size)
    }

    @Test
    fun `a delivered venue invalidation forgets the decision`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        publishTimer(version = 2L, timer = null)

        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        replicator.replicate()
        replicator.replicate()

        assertEquals(listOf(connection to venueId), sender.invalidations.map { it.first as TestConnection to it.second })
        assertEquals(1, decisionsTo(connection).size, "The client drops the decision with the venue")
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a replacement match sends no decision while an older removal of the venue is still finishing`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        publishTimer(version = 2L, timer = null)
        val gate = CompletableDeferred<Unit>()
        sender.onNextInvalidation = { gate.await() }
        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        val delivering = launch { replicator.replicate() }
        runCurrent()
        replicator.requestVenueInvalidation(venueId, capturedConnections = setOf(connection), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        replicator.replicate()

        val replacement = timedGame(venueId, hostId, secondId)
        store.putGame(replacement)
        val replacementTimer = activeTimer(replacement, hostId, store.published.value.loadGeneration, startedAt = 2.seconds)
        publishTimer(version = 3L, timer = replacementTimer)
        clock.now = 4.seconds
        replicator.synchronize(venueId, correctDecision = true)
        replicator.correctAll()

        assertEquals(1, decisionsTo(connection).size, "Nothing is sent until the older removal finishes")
        gate.complete(Unit)
        delivering.join()
        replicator.replicate()
        val expected = ObserverDecisionDelivery.Active(replacementTimer.decision.phase, replacementTimer.timer.statusAt(4.seconds), TestDecisionPrompt)
        assertEquals(listOf(expected), decisionsTo(connection).drop(1), "The replacement decision is sent with its own timer once the removal finished")

        clock.now = 6.seconds
        replicator.synchronize(venueId, correctDecision = true)
        val corrected = assertIs<ObserverDecisionDelivery.Active>(decisionsTo(connection).last())
        assertEquals(replacementTimer.timer.statusAt(6.seconds), corrected.remaining, "A direct synchronization after the removal corrects the replacement timer")
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `the old match's timer sample is never sent for the replacement match on either path`() = runTest {
        store.putGame(game)
        publishTimer(version = 1L, timer = hostTimer())
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        val gate = CompletableDeferred<Unit>()
        sender.onNextInvalidation = { gate.await() }
        replicator.requestVenueInvalidation(venueId, capturedConnections = setOf(connection), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        val delivering = launch { replicator.replicate() }
        runCurrent()
        val replacement = timedGame(venueId, hostId, secondId)
        store.putGame(replacement)
        clock.now = 3.seconds
        replicator.synchronize(venueId, correctDecision = true)
        replicator.correctAll()
        gate.complete(Unit)
        delivering.join()
        replicator.replicate()
        replicator.synchronize(venueId, correctDecision = true)
        replicator.correctAll()
        replicator.replicate()

        assertEquals(emptyList(), decisionsTo(connection).drop(1), "The old sample still published is not a decision of the replacement match")
        val replacementTimer = activeTimer(replacement, hostId, store.published.value.loadGeneration, startedAt = 2.seconds)
        publishTimer(version = 2L, timer = replacementTimer)
        clock.now = 4.seconds
        replicator.replicate()
        val expected = ObserverDecisionDelivery.Active(replacementTimer.decision.phase, replacementTimer.timer.statusAt(4.seconds), TestDecisionPrompt)
        assertEquals(listOf(expected), decisionsTo(connection).drop(1), "Only the replacement's own sample becomes its decision")
    }
}
