@file:OptIn(ExperimentalCoroutinesApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationBatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationBatchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TablePresentationOwnership] 的場次歸屬、開局項目順序與忙碌標記測試。測試執行緒就是佇列擷取的伺服器執行緒，由測試決定何時處理。 */
class TablePresentationOwnershipTest {
    /** 排入時就讓整桌忙碌，開始時仍是這一場就收到同一份對局，完成後釋放。 */
    @Test
    fun `work of the current match runs with its game and holds the table until done`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { _, owned -> received += owned }

        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.drain()
        assertEquals(listOf(game), received)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 開始前換成別場時略過工作，並釋放它取得的忙碌標記。 */
    @Test
    fun `work of a replaced match is skipped and releases its lease`() {
        val fixture = PresentationOwnershipFixture()
        val old = fixture.lookup.host(fixture.venueId)
        var ran = false
        fixture.ownership.launch(fixture.venueId, old.matchId, "draw settlement", blocksTable = true) { _, _ -> ran = true }

        fixture.lookup.host(fixture.venueId)
        fixture.drain()

        assertFalse(ran)
        fixture.lookup.host(fixture.venueId, old.matchId)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 加入之後桌子重建過，或加入時桌子不可用：工作略過並釋放忙碌標記；同一次重建期間加入的工作照常執行。 */
    @Test
    fun `work enqueued before a rebuild or while unavailable is skipped`() {
        var activation: Long? = 1L
        val fixture = PresentationOwnershipFixture(activations = { activation })
        val game = fixture.lookup.host(fixture.venueId)
        val ran = mutableListOf<String>()
        fixture.ownership.launch(fixture.venueId, game.matchId, "before rebuild", blocksTable = true) { _, _ -> ran += "before rebuild" }
        activation = null
        fixture.ownership.launch(fixture.venueId, game.matchId, "while missing", blocksTable = true) { _, _ -> ran += "while missing" }
        activation = 2L
        fixture.ownership.launch(fixture.venueId, game.matchId, "after rebuild", blocksTable = true) { _, _ -> ran += "after rebuild" }

        fixture.drain()

        assertEquals(listOf("after rebuild"), ran)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 加入的工作在結算之前都算作場地未完成的工作，包括場地範圍的工作；被拒絕的加入不算。 */
    @Test
    fun `accepted work stays outstanding until it settles`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = false) { _, _ -> }
        fixture.ownership.launchForVenue(fixture.venueId, "clear", capture = { }) { _, _ -> }

        assertTrue(fixture.ownership.outstanding.has(fixture.venueId))
        fixture.drain()
        assertFalse(fixture.ownership.outstanding.has(fixture.venueId))

        val refused = PresentationOwnershipFixture(start = false)
        refused.ownership.launchForVenue(refused.venueId, "clear", capture = { }) { _, _ -> }
        assertFalse(refused.ownership.outstanding.has(refused.venueId))
    }

    /** 本體丟錯的工作結算後，場地記為有中斷的呈現，直到桌子重建；正常走完的工作不記。 */
    @Test
    fun `work that fails marks the venue incomplete until it is repaired`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val outstanding = fixture.ownership.outstanding

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = false) { _, _ -> }
        fixture.drain()
        assertFalse(outstanding.isIncomplete(fixture.venueId))

        fixture.ownership.launchForVenue(fixture.venueId, "clear", capture = { }) { _, _ -> error("injected failure") }
        fixture.drain()
        assertFalse(outstanding.has(fixture.venueId))
        assertTrue(outstanding.isIncomplete(fixture.venueId))

        outstanding.repaired(fixture.venueId)
        assertFalse(outstanding.isIncomplete(fixture.venueId))
    }

    /** 整桌擺完時，只有從開始擺放之後沒有新的中斷，才忘記先前中斷的呈現。 */
    @Test
    fun `a full layout clears the incomplete mark only without a newer interruption`() {
        val fixture = PresentationOwnershipFixture()
        val outstanding = fixture.ownership.outstanding
        fun fail() {
            fixture.ownership.launchForVenue(fixture.venueId, "clear", capture = { }) { _, _ -> error("injected failure") }
            fixture.drain()
        }

        assertNull(outstanding.incompleteMark(fixture.venueId))
        fail()
        val interrupted = outstanding.incompleteMark(fixture.venueId)
        fail()
        outstanding.repairedSince(fixture.venueId, interrupted)
        assertTrue(outstanding.isIncomplete(fixture.venueId))

        outstanding.repairedSince(fixture.venueId, outstanding.incompleteMark(fixture.venueId))
        assertFalse(outstanding.isIncomplete(fixture.venueId))
    }

    /** 帶擷取的加入在加入當下擷取，執行時收到擷取的內容，不是執行當下的狀態。 */
    @Test
    fun `venue work receives what was captured when it was enqueued`() {
        val fixture = PresentationOwnershipFixture()
        var state = "at enqueue"
        val received = mutableListOf<String>()

        fixture.ownership.launchForVenue(fixture.venueId, "clear", capture = { state }) { _, captured -> received += captured }
        state = "at run"
        fixture.drain()

        assertEquals(listOf("at enqueue"), received)
    }

    /** 開局範圍的帶擷取加入同樣在加入當下擷取；開始時已不是這個開局就不執行。 */
    @Test
    fun `opening work receives its capture and is skipped for another opening`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        var state = 1
        val received = mutableListOf<Int>()

        fixture.ownership.launch(fixture.venueId, game.matchId, 0L, "clear wall", blocksTable = true, capture = { state }) { _, captured, _ -> received += captured }
        state = 2
        fixture.drain()
        fixture.ownership.launch(fixture.venueId, game.matchId, 1L, "clear wall", blocksTable = true, capture = { state }) { _, captured, _ -> received += captured }
        fixture.drain()

        assertEquals(listOf(1), received)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 佇列不接受時不擷取也不執行。 */
    @Test
    fun `refused venue work neither captures nor runs`() {
        val fixture = PresentationOwnershipFixture(start = false)
        var captured = false
        var ran = false

        fixture.ownership.launchForVenue(fixture.venueId, "clear", capture = { captured = true }) { _, _ -> ran = true }
        fixture.drain()

        assertFalse(captured)
        assertFalse(ran)
    }

    /** 開局項目依發布順序開始一次，不論哪一次排空先輪到。 */
    @Test
    fun `opening items start in publish order`() {
        val fixture = PresentationOwnershipFixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()

        listOf("wall", "dice", "deal").forEach { stage ->
            fixture.opening(matchId, stage) { awaitHolds ->
                awaitHolds()
                order += stage
            }
        }
        fixture.drain()

        assertEquals(listOf("wall", "dice", "deal"), order)
    }

    /** 會掛起的開局項目先做完掛起前的工作，之後加入的工作才開始；項目的結算在忙碌標記釋放之前執行。 */
    @Test
    fun `a suspending opening item starts before later work and settles before its lease is released`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val order = mutableListOf<String>()
        val wallLanded = CompletableDeferred<Unit>()

        fixture.opening(game.matchId, "wall", onSettle = { order += "wall settled, busy ${fixture.busyTracker.isBusy(fixture.venueId)}" }) {
            order += "wall placed"
            wallLanded.await()
            order += "wall landed"
        }
        fixture.ownership.launch(fixture.venueId, game.matchId, 0L, "step", blocksTable = false) { _, _ -> order += "step" }
        fixture.drain()

        assertEquals(listOf("wall placed", "step"), order)
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        wallLanded.complete(Unit)
        fixture.drain()
        assertEquals(listOf("wall placed", "step", "wall landed", "wall settled, busy true"), order)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 被認領時公開的結果，之後開始的工作在開始時就看得到；比它先加入的工作看不到。 */
    @Test
    fun `a claimed item is visible to work that starts after it`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val order = mutableListOf<String>()
        var barrier: CompletableDeferred<Unit>? = null
        val completion = CompletableDeferred<Unit>()
        val dealt = CompletableDeferred<Unit>()

        fun step(name: String) {
            var seen: CompletableDeferred<Unit>? = null
            fixture.ownership.launchSuspending(fixture.venueId, game.matchId, 0L, name, blocksTable = true, onStart = { seen = barrier }) { work ->
                seen?.join()
                work.effect { order += name }
            }
        }
        step("earlier step")
        fixture.opening(game.matchId, "deal", onClaim = { barrier = completion }) {
            dealt.await()
            order += "deal"
            completion.complete(Unit)
        }
        step("later step")
        fixture.drain()
        dealt.complete(Unit)
        fixture.drain()

        assertEquals(listOf("earlier step", "deal", "later step"), order)
    }

    /** 開局項目在加入時就讓整桌忙碌，場次提交前不算，提交後立即算。 */
    @Test
    fun `an opening item published before the match is committed counts once committed`() {
        val fixture = PresentationOwnershipFixture()
        val matchId = Uuid.random()

        fixture.opening(matchId, "wall") {}

        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.lookup.host(fixture.venueId, matchId)
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.drain()
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 失敗的開局項目不影響後面的項目，並照常結算、釋放標記。 */
    @Test
    fun `a failing opening item does not stop later items`() {
        val fixture = PresentationOwnershipFixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()

        fixture.opening(matchId, "wall", onSettle = { order += "wall settled" }) { error("wall failed") }
        fixture.opening(matchId, "deal") { order += "deal" }
        fixture.drain()

        assertEquals(setOf("wall settled", "deal"), order.toSet())
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 項目內容拒絕加入時不加入，取得的忙碌標記當場釋放；佇列拒絕時也一樣。 */
    @Test
    fun `a refused opening item keeps no lease`() {
        val fixture = PresentationOwnershipFixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId

        val accepted = fixture.ownership.submitOpening(fixture.venueId, matchId, "dice", blocksTable = true) { null }
        val stopped = PresentationOwnershipFixture(start = false)
        val stoppedMatchId = stopped.lookup.host(stopped.venueId).matchId
        val refused = stopped.opening(stoppedMatchId, "wall") {}

        assertFalse(accepted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        assertFalse(refused)
        assertFalse(stopped.busyTracker.isBusy(stopped.venueId))
    }

    /** 舊場的工作卡在確認之前，新場的開局先註冊完，放行後舊工作略過，新場的標記不受影響。 */
    @Test
    fun `work held before its check is skipped after the next match registers`() {
        val release = CompletableDeferred<Unit>()
        val fixture = PresentationOwnershipFixture(hold = { _, _, operation -> if (operation == "old settlement" || operation == "new deal") release.await() })
        val oldMatchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()
        fixture.ownership.launch(fixture.venueId, oldMatchId, "old settlement", blocksTable = true) { _, _ -> order += "old settlement" }
        fixture.drain()

        val newMatchId = fixture.lookup.host(fixture.venueId).matchId
        fixture.opening(newMatchId, "wall") { awaitHolds ->
            awaitHolds()
            order += "wall"
        }
        fixture.drain()
        val newWork = fixture.ownership.launch(fixture.venueId, newMatchId, "new deal", blocksTable = true) { _, _ -> }
        fixture.drain()
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        release.complete(Unit)
        fixture.drain()

        assertEquals(listOf("wall"), order)
        assertTrue(newWork.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /**
     * 新的一場的工作在加入時取得表演識別碼後停在等待點，舊場的工作才晚到：舊場拿不到識別碼、不執行，新的一場放行後以原本的
     * 識別碼執行，識別碼仍有效。
     */
    @Test
    fun `late work of a replaced match gets no presentation key and leaves the next match's key active`() {
        val release = CompletableDeferred<Unit>()
        val fixture = PresentationOwnershipFixture(hold = { _, _, operation -> if (operation == "new settlement") release.await() })
        val presentations = ActiveTablePresentations { venueId -> fixture.lookup.currentGame(venueId)?.matchId }
        val old = fixture.lookup.host(fixture.venueId)
        val next = fixture.lookup.host(fixture.venueId)
        val captured = mutableMapOf<String, Uuid?>()
        val ran = mutableListOf<String>()
        val shown = mutableListOf<String>()
        fun launch(name: String, game: Game) = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = name,
            blocksTable = true,
            capture = { presentations.admit(fixture.venueId, game.matchId).also { captured[name] = it } },
        ) { _, key, _ ->
            ran += name
            if (key != null && presentations.isActive(fixture.venueId, key)) shown += name
        }

        launch("new settlement", next)
        fixture.drain()
        launch("late old settlement", old)
        fixture.drain()
        assertEquals(emptyList(), ran, "the next match's work is still held and the late work is skipped")
        release.complete(Unit)
        fixture.drain()

        assertNull(captured.getValue("late old settlement"))
        val nextKey = assertNotNull(captured.getValue("new settlement"))
        assertEquals(listOf("new settlement"), ran)
        assertEquals(listOf("new settlement"), shown)
        assertTrue(presentations.isActive(fixture.venueId, nextKey))
    }

    /** 帶開局世代的工作只交給同一個開局：同場換成下一個開局時略過，並釋放標記。 */
    @Test
    fun `opening work of a replaced opening in the same match is skipped`() {
        val fixture = PresentationOwnershipFixture()
        val first = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()
        fixture.ownership.launch(fixture.venueId, first.matchId, first.openingGeneration, "old step", blocksTable = true) { _, owned -> received += owned }

        val next = fixture.lookup.host(fixture.venueId, first.matchId, openingGeneration = first.openingGeneration + 1)
        fixture.ownership.launch(fixture.venueId, next.matchId, next.openingGeneration, "new step", blocksTable = true) { _, owned -> received += owned }
        fixture.drain()

        assertEquals(listOf(next), received)
        assertFalse(fixture.ownership.hosts(fixture.venueId, first.matchId, first.openingGeneration))
        assertTrue(fixture.ownership.hosts(fixture.venueId, next.matchId, next.openingGeneration))
        assertSame(next, fixture.ownership.ownedGame(fixture.venueId, next.matchId))
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 局範圍的工作只交給產生它的那一局：同一個開局前進到下一局、或換成下一個開局時略過，並釋放標記；同一局照常執行。 */
    @Test
    fun `round work of an earlier round or opening is skipped`() {
        val fixture = PresentationOwnershipFixture()
        val first = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<String>()
        fun launch(name: String, openingGeneration: Long, roundSerial: Int) = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = first.matchId,
            openingGeneration = openingGeneration,
            roundSerial = roundSerial,
            operation = name,
            blocksTable = true,
            capture = { name },
        ) { _, captured, _ -> received += captured }

        launch("first round", first.openingGeneration, first.tableState.roundSerial)
        launch("next round", first.openingGeneration, first.tableState.roundSerial + 1)
        val next = fixture.lookup.host(fixture.venueId, first.matchId, first.openingGeneration, roundSerial = first.tableState.roundSerial + 1)
        fixture.drain()
        launch("replaced opening", next.openingGeneration, next.tableState.roundSerial)
        fixture.lookup.host(fixture.venueId, first.matchId, next.openingGeneration + 1, roundSerial = next.tableState.roundSerial)
        fixture.drain()

        assertEquals(listOf("next round"), received)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 局範圍的工作已取得忙碌標記並停在等待點時佇列關閉：本體不執行，忙碌標記由結算釋放。 */
    @Test
    fun `round work held when the queue closes never runs and releases its lease`() {
        val release = CompletableDeferred<Unit>()
        var held = false
        val fixture = PresentationOwnershipFixture(
            hold = { _, _, _ ->
                held = true
                release.await()
            },
        )
        val game = fixture.lookup.host(fixture.venueId)
        var ran = false

        val work = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = "win",
            blocksTable = true,
            capture = {},
        ) { _, _, _ -> ran = true }
        fixture.drain()
        assertTrue(held)
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))

        fixture.queue.close()
        fixture.drain()

        assertFalse(ran)
        assertTrue(work.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /**
     * 局範圍工作的進度通知：接受時在呼叫返回之前通知，開始時通知；確認局時場地已前進到下一局就通知過時與確認當下的對局，再通知略過；
     * 同一局照常執行，不通知過時或略過。
     */
    @Test
    fun `round work reports acceptance, start and a stale round`() {
        val fixture = PresentationOwnershipFixture()
        val first = fixture.lookup.host(fixture.venueId)
        val events = mutableListOf<String>()
        fun launch(name: String, roundSerial: Int) = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = first.matchId,
            openingGeneration = first.openingGeneration,
            roundSerial = roundSerial,
            operation = name,
            blocksTable = true,
            capture = {},
            onAccepted = { events += "$name accepted" },
            onStart = { events += "$name started" },
            onStale = { game -> events += "$name stale at ${game?.tableState?.roundSerial}" },
            onSkipped = { events += "$name skipped" },
        ) { _, _, _ -> events += "$name ran" }

        launch("old", first.tableState.roundSerial)
        assertEquals(listOf("old accepted"), events, "Accepted before the call returns, nothing started yet")
        val next = fixture.lookup.host(fixture.venueId, first.matchId, first.openingGeneration, roundSerial = first.tableState.roundSerial + 1)
        launch("current", next.tableState.roundSerial)
        fixture.drain()

        assertEquals(
            expected = listOf(
                "old accepted",
                "current accepted",
                "old started",
                "old stale at ${next.tableState.roundSerial}",
                "old skipped",
                "current started",
                "current ran",
            ),
            actual = events,
        )
    }

    /** 局範圍工作停在等待點時佇列關閉：開始過，但沒有走到確認局，不通知過時或略過。 */
    @Test
    fun `round work held when the queue closes reports only its start`() {
        val release = CompletableDeferred<Unit>()
        val fixture = PresentationOwnershipFixture(hold = { _, _, _ -> release.await() })
        val game = fixture.lookup.host(fixture.venueId)
        val events = mutableListOf<String>()

        fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = "draw",
            blocksTable = true,
            capture = {},
            onStart = { events += "started" },
            onStale = { events += "stale" },
            onSkipped = { events += "skipped" },
        ) { _, _, _ -> events += "ran" }
        fixture.drain()
        fixture.queue.close()
        fixture.drain()

        assertEquals(listOf("started"), events)
    }

    /** 佇列不接受的局範圍工作不通知接受、開始、過時或略過。 */
    @Test
    fun `refused round work reports nothing`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        fixture.queue.close()
        val events = mutableListOf<String>()

        fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = "draw",
            blocksTable = true,
            capture = {},
            onAccepted = { events += "accepted" },
            onStart = { events += "started" },
            onStale = { events += "stale" },
            onSkipped = { events += "skipped" },
        ) { _, _, _ -> events += "ran" }
        fixture.drain()

        assertEquals(emptyList(), events)
    }

    /** 工作結算時通知本體丟出的例外（略過的工作沒有例外），通知當下忙碌標記已釋放。 */
    @Test
    fun `settlement listeners receive the body failure after the lease is released`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val failure = IllegalStateException("body failed")
        val settled = mutableListOf<Triple<String, Throwable?, List<String>>>()
        fixture.settlementListeners.register { _, _, operation, thrown ->
            settled += Triple(operation, thrown, fixture.busyTracker.pendingOperations(fixture.venueId))
        }
        fun launch(name: String, roundSerial: Int, block: () -> Unit) = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = roundSerial,
            operation = name,
            blocksTable = true,
            capture = {},
        ) { _, _, _ -> block() }

        var staleRan = false
        launch("throws", game.tableState.roundSerial) { throw failure }
        launch("skipped", game.tableState.roundSerial + 1) { staleRan = true }
        assertEquals(listOf("skipped", "throws"), fixture.busyTracker.pendingOperations(fixture.venueId).sorted())
        fixture.drain()

        assertFalse(staleRan, "Work of another round must be skipped.")
        assertEquals(
            expected = listOf(Triple("throws", failure, listOf("skipped")), Triple<String, Throwable?, List<String>>("skipped", null, emptyList())),
            actual = settled,
        )
    }

    /** 被拒絕的加入也通知結算；通知丟錯只記錄，不傳給呼叫端，回傳的工作仍已完成。 */
    @Test
    fun `a refused submission notifies and a failing listener does not reach the caller`() {
        val fixture = PresentationOwnershipFixture(start = false)
        val game = fixture.lookup.host(fixture.venueId)
        val notified = mutableListOf<String>()
        fixture.settlementListeners.register { _, _, operation, _ ->
            notified += operation
            throw IllegalStateException("listener failed")
        }

        val work = fixture.ownership.launch(fixture.venueId, game.matchId, "refused", blocksTable = true) { _, _ -> }

        assertEquals(listOf("refused"), notified)
        assertTrue(work.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 加入準備失敗而撤銷時，通知之前已放掉忙碌標記，回傳的工作已完成，本體不執行。 */
    @Test
    fun `a refusal after the admission preparation notifies after the lease is released`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val busyAtNotification = mutableListOf<Boolean>()
        var pendingAtCapture = emptyList<String>()
        fixture.settlementListeners.register { _, _, _, _ -> busyAtNotification += fixture.busyTracker.isBusy(fixture.venueId) }
        var ran = false

        val work = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = "win",
            blocksTable = true,
            capture = {
                pendingAtCapture = fixture.busyTracker.pendingOperations(fixture.venueId)
                throw IllegalStateException("capture failed")
            },
        ) { _, _, _ -> ran = true }

        assertEquals(listOf("win"), pendingAtCapture, "The lease must be held when the preparation fails.")
        assertEquals(listOf(false), busyAtNotification, "The listener must run once, after the lease rollback.")
        assertTrue(work.isCompleted)
        fixture.drain()
        assertFalse(ran)
    }

    /** 佇列關閉之後才加入的局範圍工作被拒絕：不進入加入準備（不擷取、不取得忙碌標記），也不執行。 */
    @Test
    fun `round work submitted after the queue closed is refused without a lease`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        fixture.queue.close()
        var ran = false
        var captured = false

        val work = fixture.ownership.launchForRound(
            venueId = fixture.venueId,
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            roundSerial = game.tableState.roundSerial,
            operation = "win",
            blocksTable = true,
            capture = { captured = true },
        ) { _, _, _ -> ran = true }

        assertTrue(work.isCompleted)
        assertFalse(captured, "A closed queue must refuse before the admission preparation.")
        assertEquals(emptyList<String>(), fixture.busyTracker.pendingOperations(fixture.venueId))
        fixture.drain()
        assertFalse(ran)
    }

    /** 佇列不接受加入時，忙碌標記當場釋放，回傳的工作已完成，工作不執行。 */
    @Test
    fun `refused work releases its lease at once`() {
        val fixture = PresentationOwnershipFixture(start = false)
        val game = fixture.lookup.host(fixture.venueId)
        var ran = false

        val work = fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { _, _ -> ran = true }

        assertTrue(work.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.drain()
        assertFalse(ran)
    }

    /** 不掛起的工作在效果區段內執行：佇列在確認之前關閉時不執行，忙碌標記仍由結算釋放。 */
    @Test
    fun `work does not run once the queue closed before its effect`() {
        lateinit var fixture: PresentationOwnershipFixture
        fixture = PresentationOwnershipFixture(hold = { _, _, _ -> fixture.queue.close() })
        val game = fixture.lookup.host(fixture.venueId)
        var ran = false

        val work = fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { _, _ -> ran = true }
        fixture.drain()

        assertFalse(ran)
        assertTrue(work.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 不掛起的工作收到效果區段確認時取得的那一份對局，不是加入或開始時的對局。 */
    @Test
    fun `work receives the game its effect checked`() {
        lateinit var fixture: PresentationOwnershipFixture
        var replacement: Game? = null
        fixture = PresentationOwnershipFixture(hold = { venueId, matchId, _ -> replacement = fixture.lookup.host(venueId, matchId) })
        val game = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = false) { _, owned -> received += owned }
        fixture.drain()

        assertEquals(1, received.size)
        assertSame(checkNotNull(replacement), received.single())
    }

    /** 不限定場次的工作自己包效果區段；佇列關閉之後區段被拒絕。 */
    @Test
    fun `venue work effects are refused once the queue closed`() {
        val fixture = PresentationOwnershipFixture()
        val results = mutableListOf<Boolean>()

        fixture.ownership.launchForVenue(fixture.venueId, "clear") { context ->
            results += context.effect {}
            fixture.queue.close()
            results += context.effect {}
        }
        fixture.drain()

        assertEquals(listOf(true, false), results)
    }

    /** 不掛起的工作收到這個項目擷取的伺服器。 */
    @Test
    fun `work receives the captured server`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<FakeServerThread>()

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = false) { world, _ -> received += world }
        fixture.drain()

        assertEquals(listOf(fixture.server), received)
    }

    /** 中途等待的工作每一段寫入各自確認：同場換成下一個開局之後，之後的區段不執行。 */
    @Test
    fun `each effect of suspending work checks the opening again`() {
        val fixture = PresentationOwnershipFixture()
        val first = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()
        var later: Boolean? = null

        fixture.ownership.launchSuspending(fixture.venueId, first.matchId, first.openingGeneration, "steps", blocksTable = true) { work ->
            work.effect { received += it }
            fixture.lookup.host(fixture.venueId, first.matchId, openingGeneration = first.openingGeneration + 1)
            later = work.effect { received += it }
        }
        fixture.drain()

        assertEquals(listOf(first), received)
        assertEquals(false, later)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 開局項目的效果區段在佇列關閉後被拒絕；結算仍補完它的結果並釋放忙碌標記。 */
    @Test
    fun `an opening effect is refused once the queue closed and the item still settles`() {
        val fixture = PresentationOwnershipFixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId
        val completion = CompletableDeferred<Unit>()
        var effected: Boolean? = null

        val accepted = fixture.ownership.submitOpening(fixture.venueId, matchId, "deal", blocksTable = true) {
            OpeningAdmission(
                body = { context, awaitHolds ->
                    awaitHolds()
                    fixture.queue.close()
                    effected = context.effect {}
                },
                settlement = listOf(PresentationSettlementAction("complete the deal barrier", worldAffine = false) { completion.complete(Unit) }),
            )
        }
        fixture.drain()

        assertTrue(accepted)
        assertEquals(false, effected)
        assertTrue(completion.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 批次的每一步都有被接受的項目，全部正常結束後才有結果：完成。 */
    @Test
    fun `a batch completes after every accepted item settles`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)

        val batch = PresentationBatch.admit { steps ->
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, game.openingGeneration, "clear", blocksTable = true) { _, _ -> } }
            steps.step { fixture.opening(game.matchId, "wall") { awaitHolds -> awaitHolds() } }
            steps.step { fixture.ownership.launchForVenue(fixture.venueId, "refresh") { _ -> } }
        }
        val result = batch.result()

        assertFalse(result.isCompleted)
        fixture.drain()
        assertEquals(PresentationBatchResult.COMPLETED, result.getCompleted())
    }

    /** 封閉時的動作在所有步驟提交之後、依登記順序執行，例外中斷提交時也執行；動作內加入的工作不算這一批的成員。 */
    @Test
    fun `seal actions run after every step, also when a step throws`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val order = mutableListOf<String>()

        val batch = PresentationBatch.admit { steps ->
            steps.step {
                fixture.opening(game.matchId, "wall") { awaitHolds -> awaitHolds() }
                PresentationBatch.current()?.onSealed {
                    order += "first"
                    fixture.ownership.launchForVenue(fixture.venueId, "cleanup") { _ -> order += "cleanup ran" }
                }
            }
            steps.step { PresentationBatch.current()?.onSealed { order += "second" } }
            order += "steps done"
            error("A later step failed")
        }
        val result = batch.result()

        assertEquals(listOf("steps done", "first", "second"), order)
        assertFailsWith<IllegalStateException> { batch.onSealed {} }
        fixture.drain()
        assertEquals(PresentationBatchResult.ADMISSION_FAILED, result.getCompleted())
        assertEquals("cleanup ran", order.last())
    }

    /** 准入還沒結束時前面的項目已結算：結果等准入結束、之後的項目也結算才選定，並且算進之後項目的失敗。 */
    @Test
    fun `items settled before the batch is sealed still wait for later steps`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)
        val batch = PresentationBatch.admit { steps ->
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "clear", blocksTable = true) { _, _ -> } }
            fixture.drain()
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "wall", blocksTable = true) { _, _ -> error("wall failed") } }
        }
        val result = batch.result()

        assertFalse(result.isCompleted)
        fixture.drain()
        assertEquals(PresentationBatchResult.FAILED, result.getCompleted())
    }

    /** 佇列已關閉時一步沒有被接受的項目：准入被拒，在准入返回時就已知道。 */
    @Test
    fun `a batch step refused by a closed queue is rejected at admission`() {
        val fixture = PresentationOwnershipFixture(start = false)
        val game = fixture.lookup.host(fixture.venueId)

        val batch = PresentationBatch.admit { steps ->
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "clear", blocksTable = false) { _, _ -> } }
        }

        assertEquals(PresentationBatchResult.REJECTED, batch.result().getCompleted())
    }

    /** 佇列開放時一步沒有被接受的項目（準備回傳 null、提交丟出例外、沒有提交）：准入失敗，在准入返回時就已知道，先接受的項目照常結算。 */
    @Test
    fun `a batch step with nothing accepted by an open queue fails admission`() {
        val failures = listOf<(PresentationOwnershipFixture, Uuid) -> Unit>(
            { fixture, matchId -> fixture.ownership.submitOpening(fixture.venueId, matchId, "wall", blocksTable = true) { null } },
            { fixture, matchId ->
                fixture.ownership.submitOpening(fixture.venueId, matchId, "deal", blocksTable = true) {
                    OpeningAdmission(body = { _, _ -> }, settlement = emptyList(), publish = { error("publish failed") })
                }
            },
            { _, _ -> },
        )
        failures.forEach { failing ->
            val fixture = PresentationOwnershipFixture()
            val game = fixture.lookup.host(fixture.venueId)

            val batch = PresentationBatch.admit { steps ->
                steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "clear", blocksTable = true) { _, _ -> } }
                steps.step { failing(fixture, game.matchId) }
            }
            val result = batch.result()

            assertFalse(result.isCompleted)
            fixture.drain()
            assertEquals(PresentationBatchResult.ADMISSION_FAILED, result.getCompleted())
            assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        }
    }

    /** 提交途中丟出一般例外：准入失敗，之後的步驟不提交，批次照常回傳。 */
    @Test
    fun `an exception while admitting a batch fails admission and stops later steps`() {
        val fixture = PresentationOwnershipFixture()
        var later = false

        val batch = PresentationBatch.admit { steps ->
            steps.step { error("deriving the wall failed") }
            later = true
        }

        assertFalse(later)
        assertEquals(PresentationBatchResult.ADMISSION_FAILED, batch.result().getCompleted())
        fixture.drain()
    }

    /** 被接受的項目本體丟出例外：失敗。 */
    @Test
    fun `an accepted item that throws fails the batch`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)

        val batch = PresentationBatch.admit { steps ->
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "clear", blocksTable = true) { _, _ -> } }
            steps.step { fixture.ownership.launch(fixture.venueId, game.matchId, "wall", blocksTable = true) { _, _ -> error("wall failed") } }
        }
        val result = batch.result()
        fixture.drain()

        assertEquals(PresentationBatchResult.FAILED, result.getCompleted())
    }

    /** 佇列在項目開始之前關閉為未開始；項目停在等待點時關閉為取消。 */
    @Test
    fun `closing the queue before or during an accepted item is reported`() {
        val waiting = PresentationOwnershipFixture()
        val game = waiting.lookup.host(waiting.venueId)
        val notStarted = PresentationBatch.admit { steps ->
            steps.step { waiting.ownership.launch(waiting.venueId, game.matchId, "clear", blocksTable = true) { _, _ -> } }
        }.result()
        waiting.queue.close()
        waiting.drain()
        assertEquals(PresentationBatchResult.NOT_STARTED, notStarted.getCompleted())

        val release = CompletableDeferred<Unit>()
        val holding = PresentationOwnershipFixture(hold = { _, _, _ -> release.await() })
        val held = holding.lookup.host(holding.venueId)
        val cancelled = PresentationBatch.admit { steps ->
            steps.step { holding.ownership.launch(holding.venueId, held.matchId, "clear", blocksTable = true) { _, _ -> } }
        }.result()
        holding.drain()
        assertFalse(cancelled.isCompleted)
        holding.queue.close()
        holding.drain()
        assertEquals(PresentationBatchResult.CANCELLED, cancelled.getCompleted())
    }

    /** 提交期間其他執行緒加入的項目不是成員：這一步自己沒有被接受的項目，准入失敗。 */
    @Test
    fun `items submitted by another thread during a step are not batch members`() {
        val fixture = PresentationOwnershipFixture()
        val game = fixture.lookup.host(fixture.venueId)

        val batch = PresentationBatch.admit { steps ->
            steps.step {
                thread { fixture.ownership.launch(fixture.venueId, game.matchId, "selection", blocksTable = false) { _, _ -> } }.join()
            }
        }

        assertEquals(PresentationBatchResult.ADMISSION_FAILED, batch.result().getCompleted())
        fixture.drain()
    }

    /**
     * 在背景等待批次的結果。
     *
     * @receiver 批次。
     * @return 結果完成時完成。
     */
    private fun PresentationBatch.result(): Deferred<PresentationBatchResult> = CoroutineScope(Dispatchers.Unconfined).async { await() }
}
