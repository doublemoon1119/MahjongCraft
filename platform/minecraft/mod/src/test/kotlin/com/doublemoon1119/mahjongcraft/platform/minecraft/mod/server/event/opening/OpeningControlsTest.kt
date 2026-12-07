package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [OpeningControls] 的安裝、取代、義務轉移、失效與預約槽測試。 */
class OpeningControlsTest {
    /** 測試使用的場地。 */
    private val venueId = Uuid.random()

    /** 測試使用的場次。 */
    private val matchId = Uuid.random()

    /** 同一個開局取得同一個控制；下一個開局取代它並繼承它發布的資源與它繼承的義務。 */
    @Test
    fun `the next opening supersedes the control and inherits what it still owes`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val reservation = obligation("first reservation")
        val reset = obligation("first reset")
        assertTrue(controls.publishResource(first, reservation))
        assertTrue(controls.addObligation(first, reset))

        val second = controls.install(venueId, matchId, 1L)

        assertTrue(first.superseded)
        assertFalse(controls.isCurrent(first))
        assertTrue(controls.isCurrent(second))
        assertEquals(listOf(reservation, reset), controls.obligations(second))
        assertEquals(emptyList(), controls.obligations(first))
        assertTrue(first.controlId != second.controlId)
        assertSame(second, controls.install(venueId, matchId, 1L))
    }

    /** 中間的開局在重設前就被取代時，更早的資源跟著轉到最新的控制，不會遺失。 */
    @Test
    fun `a chain of replacements keeps the oldest resources`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val oldest = obligation("oldest reservation")
        controls.publishResource(first, oldest)
        val second = controls.install(venueId, matchId, 1L)
        val middle = obligation("middle reservation")
        controls.publishResource(second, middle)

        val third = controls.install(venueId, matchId, 2L)

        assertEquals(listOf(middle, oldest), controls.obligations(third))
        assertFalse(controls.markResetDone(third))
        controls.remove(third, middle)
        controls.remove(third, oldest)
        assertTrue(controls.markResetDone(third))
        assertTrue(third.resetDone)
    }

    /** 已被取代或失效的控制不再發布資源，也不加入義務。 */
    @Test
    fun `a replaced or invalidated control publishes nothing`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val second = controls.install(venueId, matchId, 1L)

        assertFalse(controls.publishResource(first, obligation("late")))
        assertFalse(controls.addObligation(first, obligation("late reset")))
        controls.invalidate(venueId, matchId)
        assertFalse(controls.publishResource(second, obligation("after abort")))
        assertEquals(emptyList(), controls.obligations(second))
    }

    /** 失效的控制不再是目前的開局，但留在場地上，同一個開局再加入時建立新控制並繼承它欠下的資源。 */
    @Test
    fun `an invalidated control hands its resources to the next install`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val reservation = obligation("reservation")
        controls.publishResource(first, reservation)

        controls.invalidate(venueId, Uuid.random())
        assertTrue(controls.isCurrent(first))
        controls.invalidate(venueId, matchId)

        assertFalse(controls.isCurrent(first))
        assertNull(controls.find(venueId, matchId, 0L))
        val again = controls.install(venueId, matchId, 0L)
        assertNotSame(first, again)
        assertEquals(listOf(reservation), controls.obligations(again))
    }

    /** 以擷取的控制失效只作用於它仍是目前的開局時。 */
    @Test
    fun `invalidating a captured control spares its successor`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val second = controls.install(venueId, matchId, 1L)

        controls.invalidate(first)
        assertTrue(controls.isCurrent(second))
        controls.invalidate(second)
        assertFalse(controls.isCurrent(second))
    }

    /** 預約槽：放入後關閉取出同一份；關閉後放入失敗，由放入者自己釋放。 */
    @Test
    fun `the reservation slot hands over once`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        val reservation = obligation("reservation")

        assertTrue(controls.fillReservation(control, reservation))
        assertFalse(controls.fillReservation(control, obligation("second")))
        assertSame(reservation, controls.closeReservation(control))
        assertNull(controls.closeReservation(control))

        val late = controls.install(venueId, matchId, 1L)
        assertNull(controls.closeReservation(late))
        assertFalse(controls.fillReservation(late, obligation("after close")))
    }

    /** 發牌屏障只交給確切的開局。 */
    @Test
    fun `the deal barrier is found only for its own opening`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        val barrier = CompletableDeferred<Unit>()

        assertNull(controls.dealBarrier(venueId, matchId, 0L))
        controls.publishDealBarrier(control, barrier)

        assertSame(barrier, controls.dealBarrier(venueId, matchId, 0L))
        assertNull(controls.dealBarrier(venueId, matchId, 1L))
        assertNull(controls.dealBarrier(venueId, Uuid.random(), 0L))
    }

    /** 同一次擲骰沿用同一個序號，不同的擲骰取得不同的序號。 */
    @Test
    fun `roll sequences are stable per roll`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val second = controls.install(venueId, matchId, 1L)

        val sequence = controls.rollSequence(first, 0)

        assertEquals(sequence, controls.rollSequence(first, 0))
        assertTrue(controls.rollSequence(first, 1) != sequence)
        assertTrue(controls.rollSequence(second, 0) != sequence)
    }

    /** 較新的開局已經建立控制後，較晚才送達的舊開局不建立控制，也不取代較新的控制；同一個開局照樣取得它。 */
    @Test
    fun `a late opening that is no longer the latest does not replace the newer control`() {
        val controls = OpeningControls()
        val newer = controls.install(venueId, matchId, 1L)

        assertNull(controls.joinOrInstall(venueId, matchId, 0L) { false })

        assertTrue(controls.isCurrent(newer))
        assertFalse(newer.superseded)
        assertSame(newer, controls.joinOrInstall(venueId, matchId, 1L) { false })
    }

    /**
     * 只有一個步驟的義務。
     *
     * @param name 名稱。
     * @return 義務。
     */
    private fun obligation(name: String) = RetirementObligation(name, listOf(name to {}))

    /**
     * 以仍是最新的開局取得控制。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @return 控制。
     */
    private fun OpeningControls.install(venueId: Uuid, matchId: Uuid, openingGeneration: Long): OpeningControl = checkNotNull(joinOrInstall(venueId, matchId, openingGeneration) { true })
}
