package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.FakePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.PendingLeaseReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TrackerGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 驗證牌桌呈現忙碌追蹤器的 lease 生命週期與桌間隔離。
 *
 * 測試沒有登記任何世界來源，因此只會命中 pending lease 判斷，不需要啟動 Minecraft 世界。
 */
class TablePresentationBusyTrackerTest {
    /** 同一桌的任一 lease 尚未完成時，牌桌必須保持忙碌。 */
    @Test
    fun `a table stays busy until every lease completes`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val first = tracker.beginPending(tableId, lookup.matchOf(tableId), "deal")
        val second = tracker.beginPending(tableId, lookup.matchOf(tableId), "dice")

        assertTrue(tracker.isBusy(tableId))
        first.complete()
        assertTrue(tracker.isBusy(tableId))
        second.complete()
        assertFalse(tracker.isBusy(tableId))
    }

    /** 兩條執行緒在同一桌反覆取得與完成 lease：取得之後、完成之前，牌桌一定是忙碌的，不會因為另一張 lease 同時完成而遺失。 */
    @Test
    fun `a lease taken while another completes is never lost`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val matchId = lookup.matchOf(tableId)
        val lost = AtomicInteger()
        val workers = List(WORKERS) {
            thread {
                repeat(ROUNDS) {
                    val lease = tracker.beginPending(tableId, matchId, "race")
                    if (!tracker.isBusy(tableId)) lost.incrementAndGet()
                    lease.complete()
                }
            }
        }
        workers.forEach(Thread::join)

        assertEquals(0, lost.get())
        assertFalse(tracker.isBusy(tableId))
    }

    /**
     * 排除一張 lease 的查詢只不算那一張：同一場的另一張 lease 照樣讓牌桌忙碌。
     * 忙碌閘門以預備背後的 lease 排除，不是 lease 的預備照一般查詢。
     */
    @Test
    fun `excluding a lease ignores only that lease`() {
        val tracker = tracker()
        val gate = TrackerGamePresentationBusyGate(tracker, TableActivations.UNTRACKED)
        val tableId = Uuid.random()
        val matchId = lookup.matchOf(tableId)
        val owned = PendingLeaseReservation(tracker.beginPending(tableId, matchId, "round conclusion reservation"))

        assertTrue(gate.isBusy(tableId))
        assertFalse(gate.isBusyFor(tableId, matchId, owned))
        assertFalse(gate.isProgressionBusyFor(tableId, matchId, owned))
        assertTrue(gate.isBusyFor(tableId, matchId, PresentationReservation.NONE))
        assertTrue(gate.isProgressionBusyFor(tableId, matchId, PresentationReservation.NONE))

        val other = tracker.beginPending(tableId, matchId, "round conclusion reservation")
        assertTrue(gate.isBusyFor(tableId, matchId, owned))
        assertTrue(gate.isProgressionBusyFor(tableId, matchId, owned))
        other.complete()
        assertFalse(gate.isBusyFor(tableId, matchId, owned))

        owned.release()
        assertFalse(gate.isBusy(tableId))
    }

    /** lease 重複完成必須保持冪等，不得影響同桌其他 lease。 */
    @Test
    fun `completing one lease repeatedly does not release another lease`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val first = tracker.beginPending(tableId, lookup.matchOf(tableId), "deal")
        val second = tracker.beginPending(tableId, lookup.matchOf(tableId), "draw")

        first.complete()
        first.complete()
        assertTrue(tracker.isBusy(tableId))

        second.complete()
        assertFalse(tracker.isBusy(tableId))
    }

    /** 清除 session 舊 token 後，舊 lease 完成不得誤刪新 session 的 token。 */
    @Test
    fun `an old lease cannot release a lease created after clearAll`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val oldLease = tracker.beginPending(tableId, lookup.matchOf(tableId), "old-session")

        tracker.clearAll()
        val newLease = tracker.beginPending(tableId, lookup.matchOf(tableId), "new-session")
        oldLease.complete()
        assertTrue(tracker.isBusy(tableId))

        newLease.complete()
        assertFalse(tracker.isBusy(tableId))
    }

    /** 不同牌桌的 lease 必須彼此獨立。 */
    @Test
    fun `leases on different tables are independent`() {
        val tracker = tracker()
        val firstTable = Uuid.random()
        val secondTable = Uuid.random()
        val firstLease = tracker.beginPending(firstTable, lookup.matchOf(firstTable), "first")
        val secondLease = tracker.beginPending(secondTable, lookup.matchOf(secondTable), "second")

        firstLease.complete()
        assertFalse(tracker.isBusy(firstTable))
        assertTrue(tracker.isBusy(secondTable))

        secondLease.complete()
        assertFalse(tracker.isBusy(secondTable))
    }

    /** 清除單一桌子的 lease 不得影響其他桌子。 */
    @Test
    fun `clearing one table leaves another table busy`() {
        val tracker = tracker()
        val firstTable = Uuid.random()
        val secondTable = Uuid.random()
        tracker.beginPending(firstTable, lookup.matchOf(firstTable), "first")
        tracker.beginPending(secondTable, lookup.matchOf(secondTable), "second")

        tracker.clear(firstTable, lookup.matchOf(firstTable))

        assertFalse(tracker.isBusy(firstTable))
        assertTrue(tracker.isBusy(secondTable))
    }

    /** 別場的 lease 不讓桌子忙碌：換場後舊場仍在排隊或執行的工作不擋住新場。 */
    @Test
    fun `a lease of another match does not make the table busy`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val old = tracker.beginPending(tableId, lookup.host(tableId).matchId, "old match")

        lookup.host(tableId)

        assertFalse(tracker.isBusy(tableId))
        old.complete()
    }

    /** 第一次開局在對局提交前取得的預約，提交前不讓桌子忙碌，提交後立刻生效。 */
    @Test
    fun `a reservation taken before the match is committed counts once it is committed`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val reservation = tracker.beginPending(tableId, matchId, "opening reservation")

        assertFalse(tracker.isBusy(tableId))
        lookup.host(tableId, matchId)
        assertTrue(tracker.isBusy(tableId))

        reservation.complete()
        assertFalse(tracker.isBusy(tableId))
    }

    /** 清除舊場的 lease 或舊場 lease 完成，都不會移除新場已取得的預約。 */
    @Test
    fun `clearing or completing the old match keeps the new match reservation`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val oldMatchId = lookup.host(tableId).matchId
        val oldLease = tracker.beginPending(tableId, oldMatchId, "old match")
        val newMatchId = Uuid.random()
        tracker.beginPending(tableId, newMatchId, "opening reservation")
        lookup.host(tableId, newMatchId)

        tracker.clear(tableId, oldMatchId)
        oldLease.complete()

        assertTrue(tracker.isBusy(tableId))
        tracker.clear(tableId, newMatchId)
        assertFalse(tracker.isBusy(tableId))
    }

    /** operation 名稱必須保留在 lease 上供診斷使用。 */
    @Test
    fun `a lease retains its operation name`() {
        val tracker = tracker()
        val tableId = Uuid.random()
        val lease = tracker.beginPending(tableId, lookup.matchOf(tableId), "opening-deal")

        assertEquals("opening-deal", lease.operation)
        lease.complete()
    }

    /**
     * 建立未連接世界與牌桌位置的忙碌追蹤器。
     *
     * @return 僅依待完成工作判斷忙碌狀態的測試追蹤器。
     */
    private fun tracker(): TablePresentationBusyTracker = TablePresentationBusyTracker(lookup, TableLocationRegistry()).apply { markSeeded() }

    /** 測試決定的各桌目前場次。每張桌子第一次用到時開始一場。 */
    private val lookup = FakePresentationMatchLookup()

    /**
     * 桌子目前的場次，還沒有時讓它開始一場。
     *
     * @param tableId 桌子。
     * @return 桌子目前的場次。
     */
    private fun FakePresentationMatchLookup.matchOf(tableId: Uuid): Uuid = (currentGame(tableId) ?: host(tableId)).matchId

    private companion object {
        /** 同時取得與完成 lease 的執行緒數。 */
        const val WORKERS = 4

        /** 每條執行緒取得與完成的次數。 */
        const val ROUNDS = 20_000
    }
}
