package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TablePresentationOwnership] 的場次歸屬、註冊順序與忙碌標記測試。主執行緒由測試決定何時執行。 */
class TablePresentationOwnershipTest {
    /** 排入時就讓整桌忙碌，開始時仍是這一場就收到同一份對局，完成後釋放。 */
    @Test
    fun `work of the current match runs with its game and holds the table until done`() {
        val fixture = Fixture()
        val game = fixture.lookup.host(fixture.venueId)
        val received = mutableListOf<Game>()

        fixture.ownership.launch(fixture.venueId, game.matchId, "deal", blocksTable = true) { received += it }

        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.main.drain()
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
        fixture.main.drain()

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
        fixture.main.drain()
        fixture.ownership.launchWithoutGame(fixture.venueId, "clear") { runs += "after" }
        fixture.lookup.host(fixture.venueId)
        fixture.main.drain()

        assertEquals(listOf("before"), runs)
    }

    /** 開局註冊依發布順序執行一次，不論哪一次排空先輪到。 */
    @Test
    fun `opening registrations run once in publish order`() {
        val fixture = Fixture()
        val matchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()

        listOf("wall", "dice", "deal").forEach { stage -> fixture.ownership.registerOpening(fixture.venueId, matchId, 0L, stage) { order += stage } }
        fixture.ownership.drainOpeningRegistrations(fixture.venueId)
        fixture.main.drain()

        assertEquals(listOf("wall", "dice", "deal"), order)
    }

    /** 註冊在排入時就讓整桌忙碌，場次提交前不算，提交後立即算。 */
    @Test
    fun `a registration published before the match is committed counts once committed`() {
        val fixture = Fixture()
        val matchId = Uuid.random()

        fixture.ownership.registerOpening(fixture.venueId, matchId, 0L, "wall") {}

        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.lookup.host(fixture.venueId, matchId)
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.main.drain()
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 別場的註冊略過並釋放標記，失敗的註冊不影響後面的註冊。 */
    @Test
    fun `a skipped or failing registration does not stop later registrations`() {
        val fixture = Fixture()
        val oldMatchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()
        fixture.ownership.registerOpening(fixture.venueId, oldMatchId, 0L, "old wall") { order += "old wall" }
        val newMatchId = fixture.lookup.host(fixture.venueId).matchId

        fixture.ownership.registerOpening(fixture.venueId, newMatchId, 0L, "wall") { error("wall failed") }
        fixture.ownership.registerOpening(fixture.venueId, newMatchId, 0L, "deal") { order += "deal" }
        fixture.main.drain()

        assertEquals(listOf("deal"), order)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
        fixture.lookup.host(fixture.venueId, oldMatchId)
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 舊場的工作卡在確認之前，新場的開局先註冊完，放行後舊工作略過，新場的標記不受影響。 */
    @Test
    fun `work held before its check is skipped after the next match registers`() {
        val release = CompletableDeferred<Unit>()
        val fixture = Fixture(hold = { _, _, operation -> if (operation == "old settlement") release.await() })
        val oldMatchId = fixture.lookup.host(fixture.venueId).matchId
        val order = mutableListOf<String>()
        fixture.ownership.launch(fixture.venueId, oldMatchId, "old settlement", blocksTable = true) { order += "old settlement" }
        fixture.main.drain()

        val newMatchId = fixture.lookup.host(fixture.venueId).matchId
        fixture.ownership.registerOpening(fixture.venueId, newMatchId, 0L, "wall") { order += "wall" }
        fixture.main.drain()
        val newWork = fixture.ownership.launch(fixture.venueId, newMatchId, "new deal", blocksTable = true) { release.await() }
        fixture.main.drain()
        assertTrue(fixture.busyTracker.isBusy(fixture.venueId))
        release.complete(Unit)
        fixture.main.drain()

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
        fixture.ownership.registerOpening(fixture.venueId, first.matchId, first.openingGeneration, "old wall") { received += it }

        val next = fixture.lookup.host(fixture.venueId, first.matchId, openingGeneration = first.openingGeneration + 1)
        fixture.ownership.launch(fixture.venueId, next.matchId, next.openingGeneration, "new step", blocksTable = true) { received += it }
        fixture.main.drain()

        assertEquals(listOf(next), received)
        assertFalse(fixture.ownership.hosts(fixture.venueId, first.matchId, first.openingGeneration))
        assertTrue(fixture.ownership.hosts(fixture.venueId, next.matchId, next.openingGeneration))
        assertSame(next, fixture.ownership.ownedGame(fixture.venueId, next.matchId))
        assertFalse(fixture.busyTracker.isBusy(fixture.venueId))
    }

    /** 初次發牌只交給同一場同一個開局的查詢，換場時丟棄舊場紀錄，工作完成時只移除自己。 */
    @Test
    fun `initial deal is visible only to its own match`() {
        val fixture = Fixture()
        val oldMatchId = Uuid.random()
        val newMatchId = Uuid.random()
        val oldDeal = Job()
        fixture.ownership.recordInitialDeal(fixture.venueId, oldMatchId, 0L, oldDeal)

        assertSame(oldDeal, fixture.ownership.initialDealFor(fixture.venueId, oldMatchId, 0L))
        assertNull(fixture.ownership.initialDealFor(fixture.venueId, newMatchId, 0L))
        fixture.ownership.forgetOtherMatches(fixture.venueId, newMatchId)
        assertNull(fixture.ownership.initialDealFor(fixture.venueId, oldMatchId, 0L))

        val newDeal = Job()
        fixture.ownership.recordInitialDeal(fixture.venueId, newMatchId, 0L, newDeal)
        fixture.ownership.forgetOtherMatches(fixture.venueId, newMatchId)
        oldDeal.complete()
        assertSame(newDeal, fixture.ownership.initialDealFor(fixture.venueId, newMatchId, 0L))
        assertNull(fixture.ownership.initialDealFor(fixture.venueId, newMatchId, 1L))
        newDeal.complete()
        assertNull(fixture.ownership.initialDealFor(fixture.venueId, newMatchId, 0L))
    }

    /**
     * 測試用的歸屬物件與它的協作者。
     *
     * @param hold 工作確認歸屬前的等待點。null 時不等待。
     */
    private class Fixture(hold: TablePresentationHold? = null) {
        /** 代替伺服器主執行緒。 */
        val main = QueuedDispatcher()

        /** 測試決定的場地對局。 */
        val lookup = FakePresentationMatchLookup()

        /** 只依待完成工作判斷忙碌的追蹤器。 */
        val busyTracker = TablePresentationBusyTracker(ServerHolder(), TableLocationRegistry(), lookup)

        /** 受測物件。 */
        val ownership = TablePresentationOwnership(
            matchLookup = lookup,
            busyTracker = busyTracker,
            scope = SessionBackgroundScope(TestCoroutineDispatchers(default = main, main = main)),
            dispatchers = TestCoroutineDispatchers(default = main, main = main),
            holds = TablePresentationHolds().apply { hold?.let(::register) },
        )

        /** 測試使用的場地。 */
        val venueId: Uuid = Uuid.random()
    }
}
