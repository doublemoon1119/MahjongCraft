@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import net.minecraft.core.BlockPos
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證忙碌註冊表只依已發布的來源與遊戲時間判斷，以及來源的登記、替換與關閉。 */
class TableBusyRegistryTest {
    /** 各桌目前的場次。 */
    private val lookup = FakePresentationMatchLookup()

    /** 牌桌登記的位置。 */
    private val locations = TableLocationRegistry()

    /** 受測的註冊表，已標記開檔登記完成，主世界時間為 0。 */
    private val tracker = TablePresentationBusyTracker(lookup, locations).apply {
        publishGameTimes(mapOf(OVERWORLD to 0L))
        markSeeded()
    }

    /** 開檔登記完成之前與關閉之後，每張桌都算忙碌與播放中途和牌；關閉後的寫入不生效，舊 lease 完成也沒有影響。 */
    @Test
    fun `every table is busy before seeding and after closing`() {
        val fresh = TablePresentationBusyTracker(lookup, locations)
        val tableId = Uuid.random()
        assertTrue(fresh.isBusy(tableId))
        assertTrue(fresh.isPresentingContinuingWin(tableId))
        fresh.markSeeded()
        assertFalse(fresh.isBusy(tableId))

        val lease = tracker.beginPending(tableId, lookup.host(tableId).matchId, "old")
        tracker.close()
        tracker.markSeeded()
        tracker.registerSource(FakeSource(tableId), OVERWORLD)
        lease.complete()
        assertTrue(tracker.isBusy(tableId))
        assertTrue(tracker.isPresentingContinuingWin(tableId))
        assertEquals(emptyList(), tracker.pendingOperations(tableId))
        assertEquals(0L, tracker.worldGeneration(tableId))
    }

    /** 截止時間以已發布的遊戲時間比較：到截止時間之前忙碌，之後不忙碌；維度沒有發布時間時不算。 */
    @Test
    fun `a deadline ends at the published game time`() {
        val tableId = Uuid.random()
        val source = FakeSource(tableId, until = 100L)
        tracker.registerSource(source, OVERWORLD)

        tracker.publishGameTimes(mapOf(OVERWORLD to 99L))
        assertTrue(tracker.isBusy(tableId))
        tracker.publishGameTimes(mapOf(OVERWORLD to 100L))
        assertFalse(tracker.isBusy(tableId))
        tracker.publishGameTimes(emptyMap())
        tracker.publishGameTimes(mapOf("minecraft:the_nether" to 0L))
        assertFalse(tracker.isBusy(tableId), "A dimension without a published time does not count")
    }

    /** 有開始時間的時段提早一個 tick 生效，已發布的時間落後一個 tick 時也不會漏掉。 */
    @Test
    fun `a start time counts one tick early`() {
        val tableId = Uuid.random()
        tracker.registerSource(FakeSource(tableId, from = 50L), OVERWORLD)

        tracker.publishGameTimes(mapOf(OVERWORLD to 48L))
        assertFalse(tracker.isBusy(tableId))
        tracker.publishGameTimes(mapOf(OVERWORLD to 49L))
        assertTrue(tracker.isBusy(tableId))
        tracker.publishGameTimes(mapOf(OVERWORLD to 1_000L))
        assertTrue(tracker.isBusy(tableId))
    }

    /** 同一張桌的兩個來源各自移除：只移除自己的時段，最後一個移除後才不忙碌。內容不變的重新發布不改變代數。 */
    @Test
    fun `removing one source keeps the others`() {
        val tableId = Uuid.random()
        val first = FakeSource(tableId)
        val second = FakeSource(tableId)
        tracker.registerSource(first, OVERWORLD)
        tracker.registerSource(second, OVERWORLD)
        val generation = tracker.worldGeneration(tableId)
        tracker.refreshSource(first)
        assertEquals(generation, tracker.worldGeneration(tableId))

        tracker.unregisterSource(first)
        assertTrue(tracker.isBusy(tableId))
        tracker.unregisterSource(second)
        assertFalse(tracker.isBusy(tableId))
        assertEquals(generation + 2, tracker.worldGeneration(tableId), "The generation survives an empty table")
    }

    /** 沒有進入世界（沒有登記）或已離開世界的實例，狀態改變時不發布。 */
    @Test
    fun `an unregistered instance never publishes`() {
        val tableId = Uuid.random()
        val rejected = FakeSource(tableId)
        tracker.refreshSource(rejected)
        assertFalse(tracker.isBusy(tableId))

        val left = FakeSource(tableId)
        tracker.registerSource(left, OVERWORLD)
        tracker.unregisterSource(left)
        tracker.refreshSource(left)
        assertFalse(tracker.isBusy(tableId))

        tracker.registerSource(left, OVERWORLD)
        assertTrue(tracker.isBusy(tableId), "An instance that enters again is registered again")
    }

    /** 動畫播完時重新發布，牌桌不再忙碌。 */
    @Test
    fun `a finished animation clears the table`() {
        val tableId = Uuid.random()
        val source = FakeSource(tableId)
        tracker.registerSource(source, OVERWORLD)
        source.animating = false
        tracker.refreshSource(source)
        assertFalse(tracker.isBusy(tableId))
    }

    /** 來源改綁另一張桌時從原本的桌移除。 */
    @Test
    fun `a source that changes table moves`() {
        val first = Uuid.random()
        val second = Uuid.random()
        val source = FakeSource(first)
        tracker.registerSource(source, OVERWORLD)
        source.tableId = second
        tracker.refreshSource(source)

        assertFalse(tracker.isBusy(first))
        assertTrue(tracker.isBusy(second))
    }

    /** 控制點的兩條時間軸分別是整桌忙碌與中途和牌；中途和牌不讓整桌忙碌。換場清除兩條。 */
    @Test
    fun `a controller publishes both timelines`() {
        val tableId = Uuid.random()
        val state = controllerAt(tableId, POSITION)
        state.extendContinuingWinPresentationUntil(40L)
        assertFalse(tracker.isBusy(tableId))
        assertTrue(tracker.isPresentingContinuingWin(tableId))

        state.extendPresentationUntil(100L)
        assertTrue(tracker.isBusy(tableId))
        state.beginMatch(Uuid.random())
        assertFalse(tracker.isBusy(tableId))
        assertFalse(tracker.isPresentingContinuingWin(tableId))
    }

    /** 同一位置重新附加的控制點取代舊的：舊實例之後的改變不發布。 */
    @Test
    fun `a replaced controller instance no longer publishes`() {
        val tableId = Uuid.random()
        val old = controllerAt(tableId, POSITION)
        val replacement = controllerAt(tableId, POSITION)

        old.extendPresentationUntil(100L)
        assertFalse(tracker.isBusy(tableId))
        replacement.extendPresentationUntil(100L)
        assertTrue(tracker.isBusy(tableId))
    }

    /** 同一位置換上時段相同的另一個控制點時，世界來源代數仍然加一。 */
    @Test
    fun `replacing a controller with equal deadlines advances the generation`() {
        val tableId = Uuid.random()
        controllerAt(tableId, POSITION, until = 100L)
        val generation = tracker.worldGeneration(tableId)
        controllerAt(tableId, POSITION, until = 100L)
        assertEquals(generation + 1, tracker.worldGeneration(tableId))
        assertTrue(tracker.isBusy(tableId))
    }

    /** 讀完登記位置之後牌桌搬到新位置、新位置的控制點同時發布：讀取重新進行，看到新位置的忙碌，不會以舊位置的閒置回答。 */
    @Test
    fun `a relocation during a read does not report idle`() {
        val tableId = Uuid.random()
        controllerAt(tableId, POSITION)
        var relocated = false
        tracker.afterLocationRead = {
            if (!relocated) {
                relocated = true
                controllerAt(tableId, OTHER_POSITION, until = 100L)
            }
        }

        assertTrue(tracker.isBusy(tableId))
        assertTrue(relocated)
    }

    /** 不在登記位置、時段已結束的控制點定期移除；仍在登記位置的控制點保留，之後照樣能延長。 */
    @Test
    fun `detached expired controllers are retired`() {
        val tableId = Uuid.random()
        controllerAt(tableId, OTHER_POSITION, register = false, until = 10L)
        val canonical = controllerAt(tableId, POSITION, until = 10L)
        assertEquals(2, tracker.snapshot(tableId).sources.size)

        repeat(20) { tracker.publishGameTimes(mapOf(OVERWORLD to 50L)) }
        assertEquals(1, tracker.snapshot(tableId).sources.size)
        canonical.extendPresentationUntil(100L)
        assertTrue(tracker.isBusy(tableId))
    }

    /** 寫入在通過關閉檢查之後才遇到關閉：關閉之後不留下任何 lease。 */
    @Test
    fun `a write racing with close leaves nothing behind`() {
        val tableId = Uuid.random()
        val matchId = lookup.host(tableId).matchId
        tracker.beforeUpdate = { tracker.close() }

        tracker.beginPending(tableId, matchId, "late")

        assertEquals(emptyList(), tracker.pendingOperations(tableId))
        assertTrue(tracker.isBusy(tableId))
    }

    /** 關閉之後，已附加的控制點或已登記的實體再改變，也不會重新寫進註冊表。 */
    @Test
    fun `changes after close are not recorded`() {
        val tableId = Uuid.random()
        val state = controllerAt(tableId, POSITION)
        val source = FakeSource(tableId)
        tracker.registerSource(source, OVERWORLD)
        tracker.close()

        state.restore(tableId = tableId, presentationBusyUntilGameTime = 100L, continuingWinPresentationBusyUntilGameTime = 0L, presentedMatchId = null)
        tracker.refreshSource(source)

        assertEquals(0, tracker.recordedSourceCount())
    }

    /** 被定期移除的控制點之後被登記成牌桌位置，下一次延長照樣發布。 */
    @Test
    fun `a retired controller that becomes registered publishes again`() {
        val tableId = Uuid.random()
        controllerAt(tableId, POSITION)
        val duplicate = controllerAt(tableId, OTHER_POSITION, register = false)
        repeat(20) { tracker.publishGameTimes(mapOf(OVERWORLD to 50L)) }
        assertEquals(0, tracker.snapshot(tableId).sources.size)

        locations.put(tableId, TableLocation(OVERWORLD, OTHER_POSITION.x, OTHER_POSITION.y, OTHER_POSITION.z))
        duplicate.extendPresentationUntil(100L)
        assertTrue(tracker.isBusy(tableId))
    }

    /** 已附加的控制點以存檔內容即時替換時重新發布。 */
    @Test
    fun `a live restore republishes`() {
        val tableId = Uuid.random()
        val state = controllerAt(tableId, POSITION)
        state.restore(tableId = tableId, presentationBusyUntilGameTime = 100L, continuingWinPresentationBusyUntilGameTime = 0L, presentedMatchId = null)
        assertTrue(tracker.isBusy(tableId))
        state.restore(tableId = tableId, presentationBusyUntilGameTime = 0L, continuingWinPresentationBusyUntilGameTime = 0L, presentedMatchId = null)
        assertFalse(tracker.isBusy(tableId))
    }

    /** 只算位在牌桌登記位置的控制點：同一張桌在別處的複本、搬走後的舊位置都不讓牌桌忙碌。 */
    @Test
    fun `only the controller at the registered location counts`() {
        val tableId = Uuid.random()
        val canonical = controllerAt(tableId, POSITION)
        val copy = controllerAt(tableId, OTHER_POSITION, register = false)
        copy.extendPresentationUntil(100L)
        assertFalse(tracker.isBusy(tableId))

        canonical.extendPresentationUntil(100L)
        assertTrue(tracker.isBusy(tableId))
        locations.put(tableId, TableLocation(OVERWORLD, OTHER_POSITION.x, OTHER_POSITION.y, OTHER_POSITION.z))
        assertTrue(tracker.isBusy(tableId), "The copy now sits at the registered location")
        locations.remove(tableId)
        assertFalse(tracker.isBusy(tableId))
    }

    /** 指定場次的查詢只算那一場的 lease，不讀場地目前的場次。 */
    @Test
    fun `a match-specific query counts only that match's leases`() {
        val tableId = Uuid.random()
        val matchId = Uuid.random()
        val lease = tracker.beginPending(tableId, matchId, "opening reservation")

        assertTrue(tracker.isBusyFor(tableId, matchId))
        assertFalse(tracker.isBusyFor(tableId, Uuid.random()))
        assertFalse(tracker.isBusy(tableId), "The venue has no current match yet")
        assertFalse(tracker.isBusyFor(tableId, matchId, excluding = lease))
    }

    /** 其他執行緒同時取得與完成 lease 時，伺服器執行緒發布的來源不會遺失，lease 也不會遺失。 */
    @Test
    fun `concurrent leases and source updates never lose each other`() {
        val tableId = Uuid.random()
        val matchId = lookup.host(tableId).matchId
        val lostLeases = AtomicInteger()
        val workers = List(WORKERS) {
            thread {
                repeat(ROUNDS) {
                    val lease = tracker.beginPending(tableId, matchId, "race")
                    if (!tracker.isBusyFor(tableId, matchId)) lostLeases.incrementAndGet()
                    lease.complete()
                }
            }
        }
        val source = FakeSource(tableId)
        repeat(ROUNDS) { round ->
            source.animating = round % 2 == 0
            if (round == 0) tracker.registerSource(source, OVERWORLD) else tracker.refreshSource(source)
        }
        source.animating = true
        tracker.refreshSource(source)
        workers.forEach(Thread::join)

        assertEquals(0, lostLeases.get())
        assertEquals(emptyList(), tracker.pendingOperations(tableId))
        assertTrue(tracker.isBusy(tableId), "The last published source is still there")
    }

    /**
     * 在 [position] 附加一個控制點狀態。
     *
     * @param tableId 牌桌。
     * @param position 位置。
     * @param register 同時把牌桌登記在這個位置。
     * @param until 整桌時間軸的期限。
     * @return 附加的狀態。
     */
    private fun controllerAt(
        tableId: Uuid,
        position: BlockPos,
        register: Boolean = true,
        until: Long = 0L,
    ): MahjongTableControllerState {
        if (register) locations.put(tableId, TableLocation(OVERWORLD, position.x, position.y, position.z))
        val state = MahjongTableControllerState(markDirty = {})
        state.restore(tableId = tableId, presentationBusyUntilGameTime = until, continuingWinPresentationBusyUntilGameTime = 0L, presentedMatchId = null)
        tracker.attachController(OVERWORLD, position.asLong(), state)
        return state
    }

    /**
     * 測試用的世界來源。
     *
     * @property tableId 所屬牌桌。
     * @property from 時段的開始時間。
     * @property until 時段的結束時間。
     */
    private class FakeSource(var tableId: Uuid?, val from: Long = Long.MIN_VALUE, val until: Long = Long.MAX_VALUE) : TableBusySource {
        /** 還在播放；false 時不讓牌桌忙碌。 */
        @Volatile
        var animating: Boolean = true

        override val busyTableId: Uuid? get() = tableId

        override fun busyContributions(dimensionId: String): List<TableBusyContribution> = if (animating) listOf(TableBusyContribution(TableBusyKind.WHOLE_TABLE, dimensionId, from, until)) else emptyList()
    }

    private companion object {
        /** 測試用的維度。 */
        const val OVERWORLD = "minecraft:overworld"

        /** 牌桌登記的控制點位置。 */
        val POSITION = BlockPos(1, 64, 1)

        /** 另一個位置。 */
        val OTHER_POSITION = BlockPos(10, 64, 10)

        /** 同時取得與完成 lease 的執行緒數。 */
        const val WORKERS = 3

        /** 每條執行緒與伺服器執行緒重複的次數。 */
        const val ROUNDS = 5_000
    }
}
