package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugScenarioFixtureHold] 的各種結束方式最後都放開忙碌標記，或在交接正常結束後持有到結束。 */
class DebugScenarioFixtureHoldTest {
    /** 牌桌。 */
    private val tableId = Uuid.random()

    /** 發出忙碌標記的追蹤器。 */
    private val tracker = TablePresentationBusyTracker(StorePresentationMatchLookup(AuthoritativeStateStore()), TableLocationRegistry()).apply { markSeeded() }

    /** 目前的忙碌標記數。 */
    private val leases: Int get() = tracker.pendingOperations(tableId).size

    /**
     * 取得一個忙碌標記。
     *
     * @return 忙碌標記。
     */
    private fun lease() = tracker.beginPending(tableId, Uuid.random(), "test")

    /** 開放時結束：之後的預留失敗。 */
    @Test
    fun `closing an open hold makes the reservation fail`() {
        val hold = DebugScenarioFixtureHold()
        hold.close()
        assertTrue(hold.isClosed)
        assertFalse(hold.tryReserve(Uuid.random()))
    }

    /** 預留成功時記下要換上的場次，失敗之後仍讀得到；沒有預留成功時為 null。 */
    @Test
    fun `a reservation records the match it reserves`() {
        val closed = DebugScenarioFixtureHold().apply { close() }
        assertFalse(closed.tryReserve(Uuid.random()))
        assertNull(closed.reservedMatchId)

        val matchId = Uuid.random()
        val hold = DebugScenarioFixtureHold()
        assertTrue(hold.tryReserve(matchId))
        hold.fail()
        assertEquals(matchId, hold.reservedMatchId)
    }

    /** 結束並讀預留：還沒預留時回傳 null，之後預留失敗；已預留時回傳那一場。 */
    @Test
    fun `closing reads the reservation at the cutoff`() {
        val open = DebugScenarioFixtureHold()
        assertNull(open.closeAndReservedMatchId())
        assertFalse(open.tryReserve(Uuid.random()))

        val matchId = Uuid.random()
        val reserved = DebugScenarioFixtureHold()
        assertTrue(reserved.tryReserve(matchId))
        assertEquals(matchId, reserved.closeAndReservedMatchId())
    }

    /** 正常交接後持有到結束；結束放開，重複結束沒有作用。 */
    @Test
    fun `a handed-off hold keeps its lease until closed`() {
        val hold = DebugScenarioFixtureHold()
        assertTrue(hold.tryReserve(Uuid.random()))
        hold.adopt(lease())
        hold.finishHandoff()
        assertEquals(1, leases)
        assertFalse(hold.isClosed)
        hold.close()
        hold.close()
        assertEquals(0, leases)
        assertTrue(hold.isClosed)
    }

    /** 預留之後、取得忙碌標記之前結束：照常取得，交接結束時放開。 */
    @Test
    fun `a close after the reservation releases at the handoff`() {
        val hold = DebugScenarioFixtureHold()
        assertTrue(hold.tryReserve(Uuid.random()))
        hold.close()
        assertTrue(hold.isClosed)
        hold.adopt(lease())
        assertEquals(1, leases)
        hold.finishHandoff()
        assertEquals(0, leases)
    }

    /** 交接期間結束：保留到交接結束。 */
    @Test
    fun `a close during the handoff keeps the lease until the handoff ends`() {
        val hold = DebugScenarioFixtureHold()
        hold.tryReserve(Uuid.random())
        hold.adopt(lease())
        hold.close()
        assertEquals(1, leases)
        hold.finishHandoff()
        assertEquals(0, leases)
    }

    /** 預留之後失敗：有忙碌標記時放開，之後的結束沒有作用。 */
    @Test
    fun `a failed handoff releases whatever it holds`() {
        val reserved = DebugScenarioFixtureHold()
        reserved.tryReserve(Uuid.random())
        reserved.fail()
        assertTrue(reserved.isClosed)

        val held = DebugScenarioFixtureHold()
        held.tryReserve(Uuid.random())
        held.adopt(lease())
        held.fail()
        assertEquals(0, leases)
        held.close()
        assertEquals(0, leases)
    }

    /** 預留之後的測試掛勾丟出例外：例外照常往外傳，持有直接放開，之後的結束沒有作用、也不能再取得忙碌標記。 */
    @Test
    fun `a throwing reservation hook releases the hold`() {
        val hold = DebugScenarioFixtureHold(afterReserve = { error("hook") })
        assertEquals("hook", assertFailsWith<IllegalStateException> { hold.tryReserve(Uuid.random()) }.message)
        assertTrue(hold.isClosed)
        hold.close()
        val lease = lease()
        assertFailsWith<IllegalStateException> { hold.adopt(lease) }
    }

    /** 重複預留是呼叫端的錯誤；沒有預留就取得忙碌標記也是。 */
    @Test
    fun `a second reservation and an adoption without reservation are caller errors`() {
        val hold = DebugScenarioFixtureHold()
        assertFailsWith<IllegalStateException> { hold.adopt(lease()) }
        hold.tryReserve(Uuid.random())
        assertFailsWith<IllegalStateException> { hold.tryReserve(Uuid.random()) }
    }
}
