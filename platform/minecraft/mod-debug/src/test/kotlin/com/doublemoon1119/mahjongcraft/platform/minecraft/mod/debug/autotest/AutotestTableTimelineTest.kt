package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證牌桌時間線如何累計狀態、重疊、推進次數、局數變化與時刻。 */
class AutotestTableTimelineTest {
    /** 各狀態依刻間隔加權；沒有演出、推進或計時的刻記為未歸因；重疊組合與推進從無到有的次數分開記。 */
    @Test
    fun `flags are weighted by the tick interval and overlaps are counted`() {
        val timeline = AutotestTableTimeline("riichi")
        timeline.sample(setOf(AutotestTableFlag.PRESENTING, AutotestTableFlag.NO_TIMER), 50.milliseconds, round = 1)
        timeline.sample(setOf(AutotestTableFlag.PRESENTING, AutotestTableFlag.ADVANCING), 60.milliseconds, round = 1)
        timeline.sample(setOf(AutotestTableFlag.ADVANCING), 50.milliseconds, round = 1)
        timeline.sample(setOf(AutotestTableFlag.NO_TIMER), 100.milliseconds, round = 2)
        timeline.sample(setOf(AutotestTableFlag.ADVANCING, AutotestTableFlag.TIMER_UNKNOWN), 50.milliseconds, round = null)
        timeline.sample(setOf(AutotestTableFlag.TIMER_RUNNING, AutotestTableFlag.TIMER_EXPIRED), 50.milliseconds, round = 3)

        val values = timeline.timing().values

        assertEquals(6L, values["sampledTicks"])
        assertEquals(360L, values["sampledMillis"])
        assertEquals(2L, values["presentingTicks"])
        assertEquals(110L, values["presentingMillis"])
        assertEquals(3L, values["advancingTicks"])
        assertEquals(160L, values["advancingMillis"])
        assertEquals(1L, values["unattributedTicks"])
        assertEquals(100L, values["unattributedMillis"])
        assertEquals(1L, values["timerUnknownTicks"])
        assertEquals(1L, values["overlap:presenting+advancingTicks"])
        assertEquals(60L, values["overlap:presenting+advancingMillis"])
        assertEquals(1L, values["overlap:timerRunning+timerExpiredTicks"])
        assertEquals(2L, values["advanceStartsCount"])
        assertEquals(2L, values["roundChangesCount"], "a missing round does not count as a change")
    }

    /** 第一個取樣就已在推進時不算一次推進開始，之後的轉換才算。 */
    @Test
    fun `an advance already running at the first sample is not counted`() {
        val timeline = AutotestTableTimeline("riichi")
        timeline.sample(setOf(AutotestTableFlag.ADVANCING), 50.milliseconds, round = 1)
        timeline.sample(setOf(AutotestTableFlag.NO_TIMER), 50.milliseconds, round = 1)
        timeline.sample(setOf(AutotestTableFlag.ADVANCING), 50.milliseconds, round = 1)

        assertEquals(1L, timeline.timing().values["advanceStartsCount"])
    }

    /** 同名時刻只記第一次；沒記的時刻不出現，與 0 區分。 */
    @Test
    fun `marks keep the first time and absent marks stay absent`() {
        val timeline = AutotestTableTimeline("sanma")
        assertFalse(timeline.marked("ended"))

        timeline.mark("ended", 2.seconds)
        timeline.mark("ended", 5.seconds)

        assertTrue(timeline.marked("ended"))
        val values = timeline.timing().values
        assertEquals(2_000L, values["endedAtMillis"])
        assertFalse("returnedAtMillis" in values)
        assertEquals(0L, values["sampledTicks"])
    }
}
