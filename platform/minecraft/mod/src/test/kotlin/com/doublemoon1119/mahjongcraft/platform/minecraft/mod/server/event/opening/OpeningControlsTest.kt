package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [OpeningControls] 的安裝、取代、義務轉移、退休、投擲記錄與預約槽測試。 */
class OpeningControlsTest {
    /** 測試使用的場地。 */
    private val venueId = Uuid.random()

    /** 測試使用的場次。 */
    private val matchId = Uuid.random()

    /** 同一個開局取得同一個控制；下一個開局取代它並繼承它發布的資源。 */
    @Test
    fun `the next opening supersedes the control and inherits what it still owes`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val reservation = obligation("first reservation")
        val dice = obligation("first dice")
        assertTrue(controls.publishResource(first, reservation))
        assertTrue(controls.publishResource(first, dice))

        val second = controls.install(venueId, matchId, 1L)

        assertTrue(first.superseded)
        assertFalse(controls.isCurrent(first))
        assertTrue(controls.isCurrent(second))
        assertEquals(listOf(reservation, dice), controls.obligations(second))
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

    /** 牌牆狀態只回報目前的開局：退休的開局即使已有牌牆結果也不再回報，取代它的新開局照常回報。 */
    @Test
    fun `wall state reports only the current opening`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        assertEquals(OpeningWallState.Pending, controls.wallState(venueId, matchId))
        control.wall.complete(WallOutcome.Started(time = 0L))
        assertEquals(OpeningWallState.Started, controls.wallState(venueId, matchId))
        assertNull(controls.wallState(venueId, Uuid.random()))

        assertTrue(controls.retire(control))
        assertNull(controls.wallState(venueId, matchId))
        controls.install(venueId, matchId, 1L)
        assertEquals(OpeningWallState.Pending, controls.wallState(venueId, matchId))
    }

    /** 已被取代或退休的控制不再發布資源，也不記錄投擲。 */
    @Test
    fun `a replaced or retired control publishes nothing`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val second = controls.install(venueId, matchId, 1L)

        assertFalse(controls.publishResource(first, obligation("late")))
        assertFalse(controls.recordRoll(first, rolled()) { obligation("late dice") })
        assertTrue(controls.retire(second))
        assertFalse(controls.publishResource(second, obligation("after abort")))
        assertFalse(controls.recordRoll(second, rolled()) { obligation("dice after abort") })
        assertEquals(emptyList(), controls.obligations(second))
        assertEquals(emptyList(), controls.rolledDice(second))
    }

    /** 第一次記錄投擲時一併發布清除骰子的資源，之後的投擲只記錄。 */
    @Test
    fun `the first recorded roll publishes the dice resource once`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        val firstRoll = rolled()
        val secondRoll = rolled()
        var created = 0

        assertTrue(controls.recordRoll(control, firstRoll) { obligation("dice").also { created++ } })
        assertTrue(controls.recordRoll(control, secondRoll) { obligation("dice again").also { created++ } })

        assertEquals(1, created)
        assertEquals(listOf(firstRoll, secondRoll), controls.rolledDice(control))
        val next = controls.install(venueId, matchId, 1L)
        assertEquals(listOf("dice"), controls.obligations(next).map(RetirementObligation::name))
    }

    /**
     * 退休目前的控制：標成退休、關閉預約槽、補上掛起項目的結果（已有的不變），依序履行自己的資源（依發布的相反順序）再履行
     * 繼承的義務，完成的不留下。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `retiring the current control settles waiters and fulfils everything in order`() {
        val controls = OpeningControls()
        val log = mutableListOf<String>()
        val inherited = recording("inherited", log)
        assertTrue(controls.publishResource(controls.install(venueId, matchId, -1L), inherited))
        val control = controls.install(venueId, matchId, 0L)
        val reservation = RetirementObligation(
            name = "reservation",
            matchId = matchId,
            steps = listOf(
                "clear dice" to { log += "reservation: clear dice" },
                "release" to { log += "reservation: release" },
            ),
        )
        assertTrue(controls.publishResource(control, reservation))
        assertTrue(controls.recordRoll(control, rolled()) { recording("dice", log) })
        control.dice.set(DiceOutcome.Succeeded)

        assertTrue(controls.retire(control))

        assertTrue(control.invalidated)
        assertFalse(controls.isCurrent(control))
        assertNull(controls.find(venueId, matchId, 0L, 0))
        assertSame(control, controls.current(venueId))
        assertEquals(SeatOutcome.Cancelled, control.seat.getCompleted())
        assertEquals(WallOutcome.Failed(time = null), control.wall.getCompleted())
        assertEquals(DiceOutcome.Succeeded, control.dice.get())
        assertFalse(controls.fillReservation(control, obligation("late reservation")))
        assertEquals(listOf("dice", "reservation: clear dice", "reservation: release", "inherited"), log)
        assertEquals(emptyList(), controls.obligations(control))
        assertTrue(listOf(inherited, reservation).all(RetirementObligation::isFulfilled))
    }

    /** 已有結果的等待者不被改寫；沒有結果的擲骰記為失敗。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `retiring keeps outcomes that are already set`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        control.seat.complete(SeatOutcome.Succeeded)
        control.wall.complete(WallOutcome.Started(time = 5L))

        controls.retire(control)

        assertEquals(SeatOutcome.Succeeded, control.seat.getCompleted())
        assertEquals(WallOutcome.Started(time = 5L), control.wall.getCompleted())
        assertEquals(DiceOutcome.Failed, control.dice.get())
    }

    /** 退休時失敗的步驟放回場地上的控制，下一個開局繼承它們，只重試失敗的步驟。 */
    @Test
    fun `failed steps return to the venue and the next opening retries only them`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        val log = mutableListOf<String>()
        var clearFails = true
        val reservation = RetirementObligation(
            name = "reservation",
            matchId = matchId,
            steps = listOf(
                "clear dice" to {
                    log += "clear dice"
                    check(!clearFails) { "clear failed" }
                },
                "release" to { log += "release" },
            ),
        )
        controls.publishResource(control, reservation)

        assertTrue(controls.retire(control))
        assertEquals(listOf("clear dice", "release"), log)
        assertEquals(listOf(reservation), controls.obligations(control))

        clearFails = false
        val next = controls.install(venueId, matchId, 1L)
        assertEquals(listOf(reservation), controls.obligations(next))
        assertTrue(controls.fulfil(next, reservation))
        assertEquals(listOf("clear dice", "release", "clear dice"), log)
        assertEquals(emptyList(), controls.obligations(next))
    }

    /**
     * 同一場的下一個開局在重設之前結束時，它繼承的清理在牌牆結算當下履行，不等再下一個開局；
     * 已被取代的控制沒有東西可履行，控制自己發布的資源也不在其中，所以清理不會碰到之後開局自己的資源。
     */
    @Test
    fun `a wall that settles before its reset fulfils what it inherited`() {
        val controls = OpeningControls()
        val log = mutableListOf<String>()
        val first = controls.install(venueId, matchId, 0L)
        val inherited = recording("first reservation", log)
        controls.publishResource(first, inherited)
        val second = controls.install(venueId, matchId, 1L)

        controls.settleWithoutReset(second)

        assertEquals(listOf("first reservation"), log)
        assertEquals(emptyList(), controls.obligations(second))

        val third = controls.install(venueId, matchId, 2L)
        val own = recording("third reservation", log)
        controls.publishResource(third, own)
        controls.settleWithoutReset(second)
        controls.settleWithoutReset(third)

        assertEquals(listOf("first reservation"), log, "The newer opening's own reservation stays with it")
        val fourth = controls.install(venueId, matchId, 3L)
        assertEquals(listOf(own), controls.obligations(fourth))
    }

    /** 退休履行期間安裝的新控制收到沒有完成的步驟。 */
    @Test
    fun `a control installed during retirement inherits the unfinished steps`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        lateinit var next: OpeningControl
        val failing = RetirementObligation(
            name = "failing",
            matchId = matchId,
            steps = listOf(
                element = "install the next opening and fail" to {
                    next = controls.install(venueId, matchId, 1L)
                    error("step failed")
                },
            ),
        )
        controls.publishResource(control, failing)

        assertTrue(controls.retire(control))

        assertEquals(listOf(failing), controls.obligations(next))
        assertEquals(emptyList(), controls.obligations(control))
    }

    /** 開局 A 的預約（先清骰子再釋放）轉移給 B，B 在重設前被退休：先清 A 的骰子再釋放；清除失敗時照常釋放，清除步驟留著重試。 */
    @Test
    fun `an inherited reservation is cleared before release when its heir retires`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val log = mutableListOf<String>()
        val reservation = RetirementObligation(
            name = "reservation of A",
            matchId = matchId,
            steps = listOf(
                "clear dice" to {
                    log += "clear dice of A"
                    error("clear failed")
                },
                "release" to { log += "release A" },
            ),
        )
        controls.publishResource(first, reservation)
        val second = controls.install(venueId, matchId, 1L)

        assertTrue(controls.retire(second))

        assertEquals(listOf("clear dice of A", "release A"), log)
        assertEquals(listOf(reservation), controls.obligations(second))
        assertFalse(reservation.isFulfilled)
    }

    /** 已被取代的控制退休時不做任何事；已退休的控制可再退休，只重試還留在控制上的步驟。 */
    @Test
    fun `a superseded control does not retire and a retired one retries only what remains`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L)
        val second = controls.install(venueId, matchId, 1L)
        val log = mutableListOf<String>()
        var fails = true
        val dice = RetirementObligation(
            name = "dice",
            matchId = matchId,
            steps = listOf(
                "clear" to {
                    log += "clear"
                    check(!fails) { "clear failed" }
                },
                "discard" to { log += "discard" },
            ),
        )
        controls.publishResource(second, dice)

        assertFalse(controls.retire(first))
        assertFalse(first.wall.isCompleted)
        assertTrue(controls.isCurrent(second))

        assertTrue(controls.retire(second))
        fails = false
        assertTrue(controls.retire(second))

        assertEquals(listOf("clear", "discard", "clear"), log)
        assertEquals(emptyList(), controls.obligations(second))
    }

    /**
     * 一場被移除時，之後場次的開局已取代它：
     *
     * - 只履行從它轉來、屬於它的清理（骰子、桌中央預約）。
     * - 新場次的控制、它自己的清理與掛起項目不受影響。
     */
    @Test
    fun `removing a match drains only its own cleanup from a newer match's control`() {
        val controls = OpeningControls()
        val aborted = controls.install(venueId, matchId, 0L)
        val log = mutableListOf<String>()
        assertTrue(controls.publishResource(aborted, recording("reservation of A", log)))
        assertTrue(controls.recordRoll(aborted, rolled()) { recording("dice of A", log) })
        val nextMatch = Uuid.random()
        val newer = controls.install(venueId, nextMatch, 0L)
        val reservation = recording("reservation of B", log, of = nextMatch)
        assertTrue(controls.publishResource(newer, reservation))

        controls.retireMatch(venueId, matchId)

        assertEquals(listOf("reservation of A", "dice of A"), log)
        assertEquals(emptyList(), controls.obligations(newer))
        assertFalse(reservation.isFulfilled)
        assertTrue(controls.isCurrent(newer))
        assertFalse(newer.wall.isCompleted)

        controls.retireMatch(venueId, nextMatch)

        assertTrue(newer.invalidated)
        assertEquals(listOf("reservation of A", "dice of A", "reservation of B"), log)
    }

    /**
     * 中止那一場的清理在履行期間裝上另一個開局並失敗時：
     *
     * - 只有沒完成的那一項轉給新開局，接在新開局原本的清理之後；已完成的不轉。
     * - 新開局之後重試時只執行沒完成的步驟。
     */
    @Test
    fun `cleanup that fails while another opening installs moves only the unfinished part to it`() {
        val controls = OpeningControls()
        val aborted = controls.install(venueId, matchId, 0L)
        val log = mutableListOf<String>()
        var latest: OpeningControl? = null
        var fails = true
        val flaky = RetirementObligation(
            name = "reservation of A",
            matchId = matchId,
            steps = listOf(
                "clear dice of A" to { log += "clear dice of A" },
                "release" to {
                    log += "release A"
                    if (fails) {
                        latest = controls.install(venueId, Uuid.random(), 0L)
                        error("release failed")
                    }
                },
            ),
        )
        assertTrue(controls.publishResource(aborted, flaky))
        assertTrue(controls.recordRoll(aborted, rolled()) { recording("dice of A", log) })
        val newerMatch = Uuid.random()
        val newer = controls.install(venueId, newerMatch, 0L)
        val newerDice = recording("dice of B", log, of = newerMatch)
        assertTrue(controls.publishResource(newer, newerDice))

        controls.retireMatch(venueId, matchId)

        val heir = checkNotNull(latest)
        assertEquals(listOf("clear dice of A", "release A", "dice of A"), log)
        assertEquals(listOf(newerDice, flaky), controls.obligations(heir))
        assertFalse(flaky.isFulfilled)

        fails = false
        assertTrue(controls.retire(heir))

        assertEquals(listOf("clear dice of A", "release A", "dice of A", "dice of B", "release A"), log)
        assertTrue(flaky.isFulfilled)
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

    /** 沒有擲骰或發牌項目接手時才關閉預約槽：有項目被接受時由它結算，這裡不動。 */
    @Test
    fun `an unclaimed reservation closes only without a dice or deal item`() {
        val controls = OpeningControls()
        val unclaimed = controls.install(venueId, matchId, 0L)
        val kept = obligation("unclaimed")
        assertTrue(controls.fillReservation(unclaimed, kept))
        assertSame(kept, controls.closeUnclaimedReservation(unclaimed))
        assertFalse(controls.fillReservation(unclaimed, obligation("after close")))

        listOf<OpeningControl.() -> Unit>({ diceAdmitted = true }, { dealAdmitted = true }).forEachIndexed { index, claim ->
            val claimed = controls.install(venueId, matchId, index + 1L)
            val reservation = obligation("claimed $index")
            assertTrue(controls.fillReservation(claimed, reservation))
            controls.admit(claimed, claim)
            assertNull(controls.closeUnclaimedReservation(claimed))
            assertSame(reservation, controls.closeReservation(claimed))
        }
    }

    /** 發牌屏障只交給確切的開局。 */
    @Test
    fun `the deal barrier is found only for its own opening`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L)
        val barrier = CompletableDeferred<Unit>()

        assertNull(controls.dealBarrier(venueId, matchId, 0L, 0))
        controls.publishDealBarrier(control, barrier)

        assertSame(barrier, controls.dealBarrier(venueId, matchId, 0L, 0))
        assertNull(controls.dealBarrier(venueId, matchId, 1L, 0))
        assertNull(controls.dealBarrier(venueId, Uuid.random(), 0L, 0))
    }

    /** 同一場同一個開局世代的下一局是另一個開局：取代前一局的控制並繼承它還欠的資源；同一局照樣取得同一個控制。 */
    @Test
    fun `the next hand of the same generation supersedes the previous hand`() {
        val controls = OpeningControls()
        val first = controls.install(venueId, matchId, 0L, roundSerial = 0)
        val reservation = obligation("first hand reservation")
        assertTrue(controls.publishResource(first, reservation))

        assertSame(first, controls.install(venueId, matchId, 0L, roundSerial = 0))
        val next = controls.install(venueId, matchId, 0L, roundSerial = 1)

        assertTrue(first !== next)
        assertTrue(first.superseded)
        assertTrue(controls.isCurrent(next))
        assertEquals(1, next.roundSerial)
        assertEquals(listOf(reservation), controls.obligations(next))
        assertSame(next, controls.install(venueId, matchId, 0L, roundSerial = 1))
    }

    /** 查詢與發牌屏障只交給同一局的開局，前一局或下一局都查不到。 */
    @Test
    fun `lookups of another hand of the same generation find nothing`() {
        val controls = OpeningControls()
        val control = controls.install(venueId, matchId, 0L, roundSerial = 2)
        val barrier = CompletableDeferred<Unit>()
        controls.publishDealBarrier(control, barrier)

        assertSame(control, controls.find(venueId, matchId, 0L, 2))
        assertSame(barrier, controls.dealBarrier(venueId, matchId, 0L, 2))
        assertNull(controls.find(venueId, matchId, 0L, 1))
        assertNull(controls.find(venueId, matchId, 0L, 3))
        assertNull(controls.dealBarrier(venueId, matchId, 0L, 1))
        assertNull(controls.dealBarrier(venueId, matchId, 0L, 3))
    }

    /** 下一局已經建立控制後，較晚才送達的前一局項目不建立控制，也不取代下一局的控制。 */
    @Test
    fun `a late item of the previous hand does not replace the next hand`() {
        val controls = OpeningControls()
        val next = controls.install(venueId, matchId, 0L, roundSerial = 1)

        assertNull(controls.joinOrInstall(venueId, matchId, 0L, 0) { false })

        assertTrue(controls.isCurrent(next))
        assertFalse(next.superseded)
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

        assertNull(controls.joinOrInstall(venueId, matchId, 0L, 0) { false })

        assertTrue(controls.isCurrent(newer))
        assertFalse(newer.superseded)
        assertSame(newer, controls.joinOrInstall(venueId, matchId, 1L, 0) { false })
    }

    /**
     * 只有一個步驟的義務。
     *
     * @param name 名稱。
     * @return 義務。
     */
    private fun obligation(name: String) = RetirementObligation(name, matchId, listOf(name to {}))

    /**
     * 執行時把名稱記到 [log] 的義務。
     *
     * @param name 名稱。
     * @param log 執行記錄。
     * @param of 只清理某一場確切資源時那一場的場次；作用於整個場地時為 null。
     * @return 義務。
     */
    private fun recording(name: String, log: MutableList<String>, of: Uuid = matchId) = RetirementObligation(name, of, listOf(name to { log += name }))

    /**
     * 一次投擲的記錄。
     *
     * @return 新的投擲。
     */
    private fun rolled() = RolledDice(
        rollKey = Uuid.random(),
        location = TableLocation("minecraft:overworld", 0, 64, 0),
        entityIds = listOf(Uuid.random(), Uuid.random(), Uuid.random()),
    )

    /**
     * 以仍是最新的開局取得控制。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 局。
     * @return 控制。
     */
    private fun OpeningControls.install(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int = 0): OpeningControl = checkNotNull(joinOrInstall(venueId, matchId, openingGeneration, roundSerial) { true })
}
