package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證觀察者視圖同步的收件對象、帳本、同步輪次、授權複查與互動回覆。 */
class ObserverViewReplicatorTest {
    /** 測試場地。 */
    private val venueId = Uuid.random()

    /** 房主。 */
    private val hostId = Uuid.random()

    /** 路過的玩家。 */
    private val passerId = Uuid.random()

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 可見範圍與連線。 */
    private val audience = FakeAudience()

    /** 送出紀錄。 */
    private val sender = RecordingViewSender()

    /** 計數投影。 */
    private val projector = CountingProjector(defaultProjector())

    /** 受測的同步。 */
    private val replicator = ObserverViewReplicator(store = store, projector = projector, audience = audience, sender = sender)

    /** 某條連線在某場地最後收到的視圖。 */
    private fun lastView(connection: TestConnection, id: Uuid = venueId): ObserverView? = sender.sent.lastOrNull { it.connection === connection && it.venueId == id }?.view

    /** 從另一條執行緒提交權威變更，等它完成才返回。 */
    private fun commitFromAnotherThread(action: suspend AuthoritativeStateStore.() -> Unit) {
        thread { runBlocking { store.action() } }.join()
    }

    /** 建立連線並完成初始化。 */
    private suspend fun initialized(observerId: Uuid): TestConnection {
        val connection = audience.connect(observerId)
        replicator.requestInitialization(connection)
        replicator.replicate()
        return connection
    }

    @Test
    fun `an uninitialized connection receives nothing`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        audience.connect(hostId)
        audience.track(venueId, hostId)

        replicator.replicate()

        assertTrue(sender.epochs.isEmpty())
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun `initialization announces an epoch before the full view`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)

        assertEquals<List<Pair<ObserverConnection, Long>>>(listOf(connection to sender.sent.single().epoch), sender.epochs)
        val room = assertIs<ObserverBase.Room>(sender.sent.single().view.base)
        assertTrue(room.room.isInRoom)
    }

    @Test
    fun `a failed epoch announcement is retried and no view is sent before it succeeds`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        sender.acceptEpoch = { false }
        val connection = initialized(hostId)
        replicator.replicate()
        assertTrue(sender.sent.isEmpty())

        sender.acceptEpoch = { true }
        replicator.replicate()

        assertEquals(1, sender.epochs.size)
        assertIs<ObserverBase.Room>(lastView(connection)?.base)
    }

    @Test
    fun `a member outside the visible range still receives the room and the passer receives the public room`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val host = initialized(hostId)
        val passer = initialized(passerId)
        audience.track(venueId, passerId)

        replicator.replicate()

        assertTrue(assertIs<ObserverBase.Room>(lastView(host)?.base).room.isInRoom)
        assertTrue(!assertIs<ObserverBase.Room>(lastView(passer)?.base).room.isInRoom)
    }

    @Test
    fun `leaving the visible range sends hidden and an empty venue in range is vacant`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val passer = initialized(passerId)
        audience.track(venueId, passerId)
        replicator.replicate()

        store.putRoom(venueId, null)
        replicator.replicate()
        assertEquals(ObserverBase.Vacant, lastView(passer)?.base)

        audience.track(venueId, passerId, isTracking = false)
        replicator.replicate()
        assertEquals(ObserverView.HIDDEN, lastView(passer))
        val sentCount = sender.sent.size

        replicator.replicate()
        assertEquals(sentCount, sender.sent.size, "Hidden is not sent again once the client holds it")
    }

    @Test
    fun `an unchanged venue is neither projected nor sent again`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        initialized(hostId)
        val projections = projector.count
        val sentCount = sender.sent.size

        replicator.replicate()
        replicator.replicate()

        assertEquals(projections, projector.count)
        assertEquals(sentCount, sender.sent.size)
    }

    @Test
    fun `a repeated initialization resends only venues already sent`() = runTest {
        val otherVenue = Uuid.random()
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        sender.clear()

        replicator.requestInitialization(connection)
        replicator.replicate()

        assertTrue(sender.epochs.isEmpty(), "The same connection keeps its epoch")
        assertEquals(listOf(venueId), sender.sent.map { it.venueId })
        assertTrue(otherVenue !in sender.sent.map { it.venueId })
    }

    @Test
    fun `a new connection for the same player starts a new epoch`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val first = initialized(hostId)
        val second = initialized(hostId)

        assertEquals(2, sender.epochs.size)
        assertTrue(sender.epochs[1].second > sender.epochs[0].second)
        assertIs<ObserverBase.Room>(lastView(second)?.base)
        assertTrue(sender.sent.count { it.connection === first } == 1)
    }

    @Test
    fun `a load replacement starts a new epoch and resends the full view`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        sender.clear()

        store.load(AuthoritativeStateSnapshot(rooms = mapOf(venueId to testRoom(venueId, hostId))))
        replicator.replicate()

        assertEquals(connection, sender.epochs.single().first)
        assertEquals(sender.epochs.single().second, sender.sent.single().epoch)
    }

    @Test
    fun `a failed send is retried and a delivered venue is not resent because another failed`() = runTest {
        val otherVenue = Uuid.random()
        store.putRoom(venueId, testRoom(venueId, hostId))
        store.putRoom(otherVenue, testRoom(otherVenue, hostId))
        sender.accept = { _, id -> id != otherVenue }
        initialized(hostId)
        assertEquals(listOf(venueId), sender.sent.map { it.venueId })

        sender.accept = { _, _ -> true }
        replicator.replicate()

        assertEquals(listOf(venueId, otherVenue), sender.sent.map { it.venueId })
    }

    @Test
    fun `a commit during projection discards the view and the next round sends the new one`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        val member = Uuid.random()
        val changed = testRoom(venueId, hostId, members = listOf(member))
        projector.onNextProject = { store.commitBlocking { putRoom(venueId, changed) } }
        store.putRoom(venueId, testRoom(venueId, hostId, members = listOf(Uuid.random())))
        val before = sender.sent.size

        replicator.replicate()
        assertEquals(before, sender.sent.size, "The view computed from a replaced room is not sent")

        replicator.replicate()
        assertEquals(changed.playerIds, assertIs<ObserverBase.Room>(lastView(connection)?.base).room.playerIds)
    }

    @Test
    fun `a game replaced for the same player from another thread during projection is not sent`() = runTest {
        val secondId = Uuid.random()
        store.putGame(testGame(venueId, hostId, secondId))
        val connection = initialized(hostId)
        val replacement = testGame(venueId, hostId, secondId)
        projector.onNextProject = { commitFromAnotherThread { putGame(replacement) } }
        store.putGame(testGame(venueId, hostId, secondId))
        val before = sender.sent.size

        replicator.replicate()
        assertEquals(before, sender.sent.size, "A view projected from the replaced game is not sent")

        replicator.replicate()
        assertEquals(replacement.matchId, assertIs<ObserverBase.Game>(lastView(connection)?.base).matchId)
    }

    @Test
    fun `spectating tightened from another thread during projection discards the spectator view`() = runTest {
        val game = testGame(venueId, hostId)
        store.putGame(game)
        audience.track(venueId, passerId)
        val connection = initialized(passerId)
        val tightened = game.copy(flowConfig = game.flowConfig.copy(spectatingPolicy = SpectatingPolicy.DISABLED))
        projector.onNextProject = { commitFromAnotherThread { putGame(tightened) } }
        store.putGame(game.copy(flowConfig = game.flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN)))
        val before = sender.sent.size

        replicator.replicate()
        assertEquals(before, sender.sent.size, "A spectator view projected before spectating was disabled is not sent")

        replicator.replicate()
        val published = store.published.value.snapshot
        val role = ObserverRole.roleOf(tightened, passerId, isTracking = true, isInteracting = false)
        assertEquals(defaultProjector().project(tightened, published.gameRevisions[venueId], passerId, role), lastView(connection))
    }

    @Test
    fun `a reload with a reused identifier from another thread during projection starts a new epoch`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        val reloaded = testRoom(venueId, hostId, members = listOf(Uuid.random()))
        projector.onNextProject = {
            commitFromAnotherThread { load(AuthoritativeStateSnapshot(rooms = mapOf(venueId to reloaded))) }
        }
        store.putRoom(venueId, testRoom(venueId, hostId, members = listOf(Uuid.random())))
        val before = sender.sent.size
        val epochsBefore = sender.epochs.size

        replicator.replicate()
        assertEquals(before, sender.sent.size, "A view projected from the state before the reload is not sent")

        replicator.replicate()
        assertTrue(sender.epochs.size > epochsBefore, "The reload starts a new epoch")
        assertEquals(sender.epochs.last().second, sender.sent.last().epoch)
        assertEquals(reloaded.playerIds, assertIs<ObserverBase.Room>(lastView(connection)?.base).room.playerIds)
    }

    @Test
    fun `a commit while rechecking the visible range discards the view`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        initialized(hostId)
        val changed = testRoom(venueId, hostId, members = listOf(Uuid.random()))
        store.putRoom(venueId, testRoom(venueId, hostId, members = listOf(Uuid.random())))
        audience.onNextIsTracking = { store.commitBlocking { putRoom(venueId, changed) } }
        val before = sender.sent.size

        replicator.replicate()

        assertEquals(before, sender.sent.size)
    }

    @Test
    fun `a commit inside the send keeps the checked view and converges next round`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        val checked = testRoom(venueId, hostId, members = listOf(Uuid.random()))
        val later = testRoom(venueId, hostId, members = listOf(Uuid.random()))
        store.putRoom(venueId, checked)
        sender.onNextSend = { store.commitBlocking { putRoom(venueId, later) } }

        replicator.replicate()
        assertEquals(checked.playerIds, assertIs<ObserverBase.Room>(lastView(connection)?.base).room.playerIds)

        replicator.replicate()
        assertEquals(later.playerIds, assertIs<ObserverBase.Room>(lastView(connection)?.base).room.playerIds)
    }

    @Test
    fun `an ai identifier never receives private content`() = runTest {
        val aiId = Uuid.random()
        store.putGame(testGame(venueId, hostId, secondId = aiId, secondIsAi = true))
        val connection = initialized(aiId)
        audience.track(venueId, aiId)

        replicator.replicate()

        assertTrue(sender.sent.none { it.connection === connection && it.view != ObserverView.HIDDEN })
    }

    @Test
    fun `a refresh resends only to connections that hold the venue`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        initialized(hostId)
        initialized(passerId)
        sender.clear()

        replicator.requestRefresh(venueId)
        replicator.replicate()

        assertEquals(listOf(hostId), sender.sent.map { it.connection.observerId })
    }

    @Test
    fun `an interaction reply follows the venue view with the same sample`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = audience.connect(passerId)
        replicator.requestInitialization(connection)
        replicator.replicate()
        audience.track(venueId, passerId)
        val order = mutableListOf<String>()
        sender.onNextSend = { order += "view" }
        var sample: AuthoritativeStateSnapshot? = null

        replicator.requestInteraction(
            connection = connection,
            venueId = venueId,
            reply = testReply { _, _, replySample ->
                order += "reply"
                sample = replySample
                ObserverInteractionReply.Result.DELIVERED
            },
        )
        replicator.replicate()

        assertEquals(listOf("view", "reply"), order)
        assertEquals(store.state.value.rooms[venueId], sample?.rooms?.get(venueId))
    }

    @Test
    fun `an interaction reply is retried only when it asks to and stops once discarded`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        var calls = 0
        var result = ObserverInteractionReply.Result.RETRY

        replicator.requestInteraction(
            connection = connection,
            venueId = venueId,
            reply = testReply { _, _, _ ->
                calls++
                result
            },
        )
        replicator.replicate()
        replicator.replicate()
        result = ObserverInteractionReply.Result.DISCARDED
        replicator.replicate()
        replicator.replicate()

        assertEquals(3, calls)
    }

    @Test
    fun `an interaction waits while the venue view cannot be sent`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = audience.connect(hostId)
        replicator.requestInitialization(connection)
        sender.accept = { _, _ -> false }
        var calls = 0
        replicator.requestInteraction(
            connection = connection,
            venueId = venueId,
            reply = testReply { _, _, _ ->
                calls++
                ObserverInteractionReply.Result.DELIVERED
            },
        )

        replicator.replicate()
        assertEquals(0, calls)

        sender.accept = { _, _ -> true }
        replicator.replicate()
        assertEquals(1, calls)
    }

    @Test
    fun `a venue invalidation reaches ledger holders and clears their records`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        store.putRoom(venueId, null)

        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        replicator.replicate()

        assertEquals<List<Pair<ObserverConnection, Uuid>>>(listOf(connection to venueId), sender.invalidations)
        val sentCount = sender.sent.size
        replicator.replicate()
        assertEquals(sentCount, sender.sent.size, "A cleared record is not followed by another view")
    }

    @Test
    fun `an invalidation the platform rejects keeps the ledger and the venue syncs normally`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        sender.acceptInvalidation = false

        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        replicator.replicate()

        assertTrue(sender.invalidations.isEmpty())
        assertEquals(ObserverView.HIDDEN, lastView(connection, venueId))
        sender.acceptInvalidation = true
        replicator.replicate()
        assertEquals(1, sender.invalidationCalls, "A rejected request ends instead of being retried")
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `no view is sent while an invalidation is being delivered`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        val gate = CompletableDeferred<Unit>()
        sender.onNextInvalidation = { gate.await() }
        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        val sentBefore = sender.sent.size
        val delivering = launch { replicator.replicate() }
        runCurrent()
        val otherVenueId = Uuid.random()
        store.putRoom(otherVenueId, testRoom(otherVenueId, hostId))
        val waiting = launch { replicator.replicate() }
        runCurrent()

        assertEquals(sentBefore, sender.sent.size)
        gate.complete(Unit)
        delivering.join()
        waiting.join()
        assertIs<ObserverBase.Room>(lastView(connection, otherVenueId)?.base)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a finished invalidation keeps a newer request for the same venue`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        store.putRoom(venueId, null)
        val gate = CompletableDeferred<Unit>()
        sender.onNextInvalidation = { gate.await() }
        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        val delivering = launch { replicator.replicate() }
        runCurrent()

        replicator.requestVenueInvalidation(venueId, capturedConnections = setOf(connection), requestId = Uuid.random(), isStillValid = { true }, qualifiedConnections = { emptySet() })
        gate.complete(Unit)
        delivering.join()
        replicator.replicate()

        assertEquals<List<Pair<ObserverConnection, Uuid>>>(List(2) { connection to venueId }, sender.invalidations)
    }

    @Test
    fun `an invalid invalidation is dropped and the venue syncs normally`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        initialized(hostId)
        val changed = testRoom(venueId, hostId, members = listOf(Uuid.random()))
        store.putRoom(venueId, changed)

        replicator.requestVenueInvalidation(venueId, capturedConnections = emptySet(), requestId = Uuid.random(), isStillValid = { false }, qualifiedConnections = { emptySet() })
        replicator.replicate()

        assertTrue(sender.invalidations.isEmpty())
        assertEquals(changed.playerIds, assertIs<ObserverBase.Room>(sender.sent.last().view.base).room.playerIds)
    }

    @Test
    fun `an interaction that is no longer wanted ends without waiting for the view`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = audience.connect(hostId)
        replicator.requestInitialization(connection)
        sender.accept = { _, _ -> false }
        var wanted = true
        var calls = 0
        replicator.requestInteraction(
            connection = connection,
            venueId = venueId,
            reply = testReply(isStillWanted = { wanted }) { _, _, _ ->
                calls++
                ObserverInteractionReply.Result.DELIVERED
            },
        )
        replicator.replicate()
        wanted = false
        replicator.replicate()
        wanted = true
        sender.accept = { _, _ -> true }
        replicator.replicate()

        assertEquals(0, calls)
    }

    @Test
    fun `a failed send is forced next round even when the new projection equals the ledger`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = initialized(hostId)
        store.putRoom(venueId, testRoom(venueId, hostId, members = listOf(Uuid.random())))
        sender.accept = { _, _ -> false }
        replicator.replicate()
        sender.accept = { _, _ -> true }
        val before = sender.sent.count { it.connection === connection }

        replicator.replicate()

        assertEquals(before + 1, sender.sent.count { it.connection === connection })
    }

    @Test
    fun `an interacting player outside the visible range receives the public view until the qualification ends`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val passer = initialized(passerId)
        audience.interact(venueId, passerId)

        replicator.replicate()
        assertTrue(!assertIs<ObserverBase.Room>(lastView(passer)?.base).room.isInRoom)

        audience.interact(venueId, passerId, isInteracting = false)
        replicator.replicate()
        assertEquals(ObserverView.HIDDEN, lastView(passer))
    }

    @Test
    fun `an interaction synced as hidden is dropped and never replied later`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val passer = initialized(passerId)
        var calls = 0
        replicator.requestInteraction(
            connection = passer,
            venueId = venueId,
            reply = testReply { _, _, _ ->
                calls++
                ObserverInteractionReply.Result.DELIVERED
            },
        )

        replicator.replicate()
        audience.track(venueId, passerId)
        replicator.replicate()

        assertEquals(0, calls)
        assertIs<ObserverBase.Room>(lastView(passer)?.base)
    }

    @Test
    fun `a new superseding interaction replaces only pending superseding ones for the same venue`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val connection = audience.connect(hostId)
        replicator.requestInitialization(connection)
        sender.accept = { _, _ -> false }
        val replies = mutableListOf<String>()
        fun reply(name: String, supersedes: Boolean) = testReply(supersedesPending = supersedes) { _, _, _ ->
            replies += name
            ObserverInteractionReply.Result.DELIVERED
        }
        replicator.requestInteraction(connection, venueId, reply("old click", supersedes = true))
        replicator.requestInteraction(connection, venueId, reply("leave", supersedes = false))
        replicator.replicate()
        replicator.requestInteraction(connection, venueId, reply("new click", supersedes = true))
        replicator.requestInteraction(connection, venueId, reply("kick", supersedes = false))

        sender.accept = { _, _ -> true }
        replicator.replicate()
        replicator.replicate()

        assertEquals(setOf("leave", "new click", "kick"), replies.toSet())
        assertEquals(3, replies.size)
    }

    @Test
    fun `an invalidation skips a captured connection that was replaced and reaches qualified connections once`() = runTest {
        store.putRoom(venueId, testRoom(venueId, hostId))
        val captured = audience.connect(passerId)
        val holder = audience.connect(Uuid.random())
        audience.connect(passerId)
        store.putRoom(venueId, null)

        replicator.requestVenueInvalidation(
            id = venueId,
            capturedConnections = setOf(captured, holder),
            requestId = Uuid.random(),
            isStillValid = { true },
            qualifiedConnections = { setOf(holder) },
        )
        replicator.replicate()

        assertEquals<List<Pair<ObserverConnection, Uuid>>>(listOf(holder to venueId), sender.invalidations)
    }
}
