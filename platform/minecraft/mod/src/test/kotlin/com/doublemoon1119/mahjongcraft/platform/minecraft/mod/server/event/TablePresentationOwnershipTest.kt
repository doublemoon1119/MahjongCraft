package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TablePresentationOwnership] 的場次歸屬、開局項目順序與忙碌標記測試。測試執行緒就是佇列擷取的伺服器執行緒，由測試決定何時處理。 */
class TablePresentationOwnershipTest {
    /** 排入時就讓整桌忙碌，開始時仍是這一場就收到同一份對局，完成後釋放。 */
    @Test
    fun `work of the current match runs with its game and holds the table until done`() {
        val fixture = Fixture()
        val game = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { received += it }

        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.drain()
        assertEquals(listOf(game), received)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 開始前換成別場時略過工作，並釋放它取得的忙碌標記。 */
    @Test
    fun `work of a replaced match is skipped and releases its lease`() {
        val fixture = Fixture()
        val old = fixture.lookup.host(fixture.venueId)
        var ran = false
        fixture.ownership.launch(fixture.venueId, old.matchId, "draw settlement", blocksTable = true) { ran = true }

        fixture.lookup.host(fixture.venueId)
        fixture.drain()

        assertFalse(ran)
        fixture.lookup.host(fixture.venueId, old.matchId)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 不屬於任何一場的工作在場地仍沒有對局時執行，排入後已開新場時略過。 */
    @Test
    fun `work for a venue without a match is skipped once a match starts`() {
        val fixture = Fixture()
        val runs = mutableListOf<String>()

        fixture.ownership.launchWithoutGame(fixture.venueId, "clear") { runs += "before" }
        fixture.drain()
        fixture.ownership.launchWithoutGame(fixture.venueId, "clear") { runs += "after" }
        fixture.lookup.host(fixture.venueId)
        fixture.drain()

        assertEquals(listOf("before"), runs)
    }

    /** 開局項目依發布順序開始一次，不論哪一次排空先輪到。 */
    @Test
    fun `opening items start in publish order`() {
        val fixture = Fixture()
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
        val fixture = Fixture()
        val game = fixture.lookup.host(fixture.venueId)
        val order = mutableListOf<String>()
        val wallLanded = CompletableDeferred<Unit>()

        fixture.opening(game.matchId, "wall", onSettle = { order += "wall settled, busy ${fixture.busyTracker.isBusy(fixture.venueId)}" }) {
            order += "wall placed"
            wallLanded.await()
            order += "wall landed"
        }
        fixture.ownership.launch(fixture.venueId, game.matchId, 0L, "step", blocksTable = false) { order += "step" }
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
        val fixture = Fixture()
        val game = fixture.lookup.host(fixture.venueId)
        val order = mutableListOf<String>()
        var barrier: CompletableDeferred<Unit>? = null
        val completion = CompletableDeferred<Unit>()
        val dealt = CompletableDeferred<Unit>()

        fun step(name: String) {
            var seen: CompletableDeferred<Unit>? = null
            fixture.ownership.launch(fixture.venueId, game.matchId, 0L, name, blocksTable = true, onStart = { seen = barrier }) {
                seen?.join()
                order += name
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
        val fixture = Fixture()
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
        val fixture = Fixture()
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
        val fixture = Fixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId

        val accepted = fixture.ownership.submitOpening(fixture.venueId, matchId, "dice", blocksTable = true) { null }
        val stopped = Fixture(start = false)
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
        val fixture = Fixture(hold = { _, _, operation -> if (operation == "old settlement") release.await() })
        val oldMatchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()
        fixture.ownership.launch(fixture.venueId, oldMatchId, "old settlement", blocksTable = true) { order += "old settlement" }
        fixture.drain()

        val newMatchId = fixture.lookup.host(fixture.venueId).matchId
        fixture.opening(newMatchId, "wall") { awaitHolds ->
            awaitHolds()
            order += "wall"
        }
        fixture.drain()
        val newWork = fixture.ownership.launch(fixture.venueId, newMatchId, "new deal", blocksTable = true) { release.await() }
        fixture.drain()
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        release.complete(Unit)
        fixture.drain()

        assertEquals(listOf("wall"), order)
        assertTrue(newWork.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 帶開局世代的工作只交給同一個開局：同場換成下一個開局時略過，並釋放標記。 */
    @Test
    fun `opening work of a replaced opening in the same match is skipped`() {
        val fixture = Fixture()
        val first = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()
        fixture.ownership.launch(fixture.venueId, first.matchId, first.openingGeneration, "old step", blocksTable = true) { received += it }

        val next = fixture.lookup.host(fixture.venueId, first.matchId, openingGeneration = first.openingGeneration + 1)
        fixture.ownership.launch(fixture.venueId, next.matchId, next.openingGeneration, "new step", blocksTable = true) { received += it }
        fixture.drain()

        assertEquals(listOf(next), received)
        assertFalse(fixture.ownership.hosts(fixture.venueId, first.matchId, first.openingGeneration))
        assertTrue(fixture.ownership.hosts(fixture.venueId, next.matchId, next.openingGeneration))
        assertSame(next, fixture.ownership.ownedGame(fixture.venueId, next.matchId))
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 佇列不接受加入時，忙碌標記當場釋放，回傳的工作已完成，工作不執行。 */
    @Test
    fun `refused work releases its lease at once`() {
        val fixture = Fixture(start = false)
        val game = fixture.lookup.host(fixture.venueId)
        var ran = false

        val work = fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { ran = true }

        assertTrue(work.isCompleted)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.drain()
        assertFalse(ran)
    }

    /**
     * 測試用的歸屬物件與它的協作者。
     *
     * @param hold 工作確認歸屬前的等待點。null 時不等待。
     * @param start 是否開始佇列的 session。
     */
    private class Fixture(hold: TablePresentationHold? = null, start: Boolean = true) {
        /** 代替伺服器主執行緒。 */
        val server = FakeServerThread()

        /** 呈現佇列。 */
        val queue = TablePresentationQueue<FakeServerThread>(
            tickScheduler = FakeTickScheduler(),
            sessionState = NoSessionState,
        ).also { if (start) it.startSession(server) }

        /** 測試決定的場地對局。 */
        val lookup = FakePresentationMatchLookup()

        /** 只依待完成工作判斷忙碌的追蹤器。 */
        val busyTracker = TablePresentationBusyTracker(ServerHolder(), TableLocationRegistry(), lookup)

        /** 受測物件。 */
        val ownership = TablePresentationOwnership(
            queue = queue,
            matchLookup = lookup,
            busyTracker = busyTracker,
            holds = TablePresentationHolds().apply { hold?.let(::register) },
        )

        /** 測試使用的場地。 */
        val venueId: Uuid = Uuid.random()

        /**
         * 加入一個開局項目，結算時執行 [onSettle]。
         *
         * @param matchId 項目所屬場次。
         * @param operation 項目名稱。
         * @param onSettle 結算動作。
         * @param onClaim 被認領時的動作。
         * @param body 項目本體，收到等待 holds 的函式。
         * @return 項目被接受時為 true。
         */
        fun opening(
            matchId: Uuid,
            operation: String,
            onSettle: () -> Unit = {},
            onClaim: () -> Unit = {},
            body: suspend (suspend () -> Unit) -> Unit,
        ): Boolean = ownership.submitOpening(venueId, matchId, operation, blocksTable = true) {
            OpeningAdmission(
                body = body,
                settlement = listOf(PresentationSettlementAction("settle $operation", worldAffine = false, action = onSettle)),
                onClaim = onClaim,
            )
        }

        /** 處理佇列目前能做的工作，包括工作自己加入的工作與完成後的結算。 */
        fun drain() {
            repeat(DRAIN_ROUNDS) { server.runPosted() }
        }
    }

    /** 不需要清理的 session 呈現狀態。 */
    private object NoSessionState : TablePresentationSessionState {
        override fun clearSession(): List<Pair<String, () -> Unit>> = emptyList()

        override fun fatalTeardown(): List<Pair<String, () -> Unit>> = emptyList()

        override fun hasRepairDebt(): Boolean = false

        override fun repair() = Unit
    }

    /** [Fixture.drain] 的常數所在的伴生物件。 */
    private companion object {
        /** 每次處理重複的輪數，涵蓋工作加入工作、完成後再結算的情況。 */
        const val DRAIN_ROUNDS = 4
    }
}
