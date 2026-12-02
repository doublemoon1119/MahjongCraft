package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.DecisionTimeStatus
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ActivePlayerDecisionStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTableFlag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證牌局量測採用哪些決策計時查詢結果，以及計時狀態如何對應到取樣狀態。 */
class AutotestTimerCacheTest {
    /** 這一局的對局識別碼。同一張牌桌的下一場沿用它。 */
    private val gameId = Uuid.random()

    /** 還沒有結果時為不明；查到之後，結果中沒有這一局表示沒有計時；結果太舊時回到不明。 */
    @Test
    fun `results are used only while fresh`() {
        val cache = AutotestTimerCache(maxAgeTicks = 40)
        assertEquals(setOf(AutotestTableFlag.TIMER_UNKNOWN), cache.flags(gameId, tick = 1))

        val token = checkNotNull(cache.beginPoll())
        cache.complete(token, emptyMap(), tick = 10)

        assertEquals(setOf(AutotestTableFlag.NO_TIMER), cache.flags(gameId, tick = 50))
        assertEquals(40L, cache.ageTicks(50))
        assertEquals(setOf(AutotestTableFlag.TIMER_UNKNOWN), cache.flags(gameId, tick = 51))
        assertNull(cache.ageTicks(51))
    }

    /** 同一次量測最多一筆在途；查詢失敗不改變已有的結果，但可以再查。 */
    @Test
    fun `only one poll is in flight and a failed poll keeps the last result`() {
        val cache = AutotestTimerCache(maxAgeTicks = 40)
        val first = checkNotNull(cache.beginPoll())
        assertNull(cache.beginPoll(), "a second poll started while the first was in flight")
        cache.complete(first, mapOf(gameId to mapOf(running().playerId to running())), tick = 5)

        val failed = checkNotNull(cache.beginPoll())
        cache.complete(failed, null, tick = 25)

        assertEquals(setOf(AutotestTableFlag.TIMER_RUNNING), cache.flags(gameId, tick = 30))
        checkNotNull(cache.beginPoll())
    }

    /**
     * 開始新的量測後，之前的結果作廢；量測開始前送出、之後才完成的查詢（例如同一張牌桌上一場的計時）也不採用，
     * 不會把上一場的狀態或缺樣當成這一場沒有計時。
     */
    @Test
    fun `a reset drops earlier results and polls sent before it`() {
        val cache = AutotestTimerCache(maxAgeTicks = 40)
        val earlier = checkNotNull(cache.beginPoll())
        cache.complete(earlier, mapOf(gameId to mapOf(running().playerId to running())), tick = 5)
        val late = checkNotNull(cache.beginPoll())

        cache.reset()
        assertFalse(cache.complete(late, emptyMap(), tick = 8), "a poll sent before the reset was counted in the new measurement")

        assertEquals(setOf(AutotestTableFlag.TIMER_UNKNOWN), cache.flags(gameId, tick = 9))
        val current = checkNotNull(cache.beginPoll()) { "the late poll from before the reset blocked a new one" }
        cache.complete(current, emptyMap(), tick = 12)
        assertEquals(setOf(AutotestTableFlag.NO_TIMER), cache.flags(gameId, tick = 12))
    }

    /** 倒數中與已到期分開；時間用完但還沒判定逾時也算已到期；兩者同時存在時都記。 */
    @Test
    fun `timer statuses map to running and expired`() {
        val running = running()
        val exhausted = status(base = Duration.ZERO, reserve = Duration.ZERO, timedOut = false)
        val timedOut = status(base = 1.seconds, reserve = Duration.ZERO, timedOut = true)

        assertEquals(setOf(AutotestTableFlag.NO_TIMER), AutotestTimerCache.timerFlags(emptyMap()))
        assertEquals(setOf(AutotestTableFlag.TIMER_EXPIRED), AutotestTimerCache.timerFlags(mapOf(exhausted.playerId to exhausted)))
        assertEquals(
            expected = setOf(AutotestTableFlag.TIMER_RUNNING, AutotestTableFlag.TIMER_EXPIRED),
            actual = AutotestTimerCache.timerFlags(mapOf(running.playerId to running, timedOut.playerId to timedOut)),
        )
    }

    /** @return 還在倒數的計時狀態。 */
    private fun running() = status(base = 3.seconds, reserve = Duration.ZERO, timedOut = false)

    /**
     * 建立一位座位的計時狀態。
     *
     * @param base 剩下的基本時間。
     * @param reserve 剩下的保留時間。
     * @param timedOut 是否已判定逾時。
     * @return 計時狀態。
     */
    private fun status(base: Duration, reserve: Duration, timedOut: Boolean) = ActivePlayerDecisionStatus(
        playerId = Uuid.random(),
        phase = PlayerDecisionPhase.entries.first(),
        time = DecisionTimeStatus(baseRemaining = base, reserveRemaining = reserve, isTimedOut = timedOut),
    )
}
