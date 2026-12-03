package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證 AI 決策計數只計受測牌桌、讀數相減與相加正確，並能寫成報告的量測值再讀回。 */
class AutotestAiDecisionCounterTest {
    /** 受測的牌桌。 */
    private val table = Uuid.random()

    /** 只計受測牌桌；兩次讀數相減得到期間的次數，非策略算出的結果計為異常。 */
    @Test
    fun `only tracked tables are counted between two readings`() {
        val counter = AutotestAiDecisionCounter { it == table }
        counter.onDecision(table, AiDecisionOutcome.DECIDED, 1.milliseconds)
        val before = counter.read()

        counter.onDecision(table, AiDecisionOutcome.DECIDED, 1.milliseconds)
        counter.onDecision(table, AiDecisionOutcome.TIMED_OUT, 1.milliseconds)
        counter.onDecision(table, AiDecisionOutcome.STRATEGY_FAILED, 1.milliseconds)
        counter.onDecision(Uuid.random(), AiDecisionOutcome.PREVIOUS_STILL_RUNNING, 1.milliseconds)
        val during = counter.read() - before

        assertEquals(1, during.of(AiDecisionOutcome.DECIDED))
        assertEquals(1, during.of(AiDecisionOutcome.TIMED_OUT))
        assertEquals(0, during.of(AiDecisionOutcome.PREVIOUS_STILL_RUNNING))
        assertEquals(2, during.anomalies)
    }

    /** 回報結果的工作還在執行或被取消時不結算；自行結束後結算，結束前晚到的結果也算進去。 */
    @Test
    fun `counts settle only after the reporting work finishes on its own`() {
        val counter = AutotestAiDecisionCounter { true }
        val start = counter.read()
        val work = Job()
        val pending = Job(work)
        work.complete()

        assertNull(counter.settledSince(start, work))
        counter.onDecision(table, AiDecisionOutcome.TIMED_OUT, 1.milliseconds)
        pending.complete()
        assertEquals(1, counter.settledSince(start, work)?.of(AiDecisionOutcome.TIMED_OUT))

        val cancelled = Job()
        cancelled.cancel()
        assertNull(counter.settledSince(start, cancelled))
    }

    /** 寫成量測值再讀回後相同，兩段相加；量測值缺少任一種結果時讀不回。 */
    @Test
    fun `counts round trip through a timing and add up`() {
        val counter = AutotestAiDecisionCounter { true }
        counter.onDecision(table, AiDecisionOutcome.DECIDED, 1.milliseconds)
        counter.onDecision(table, AiDecisionOutcome.PREVIOUS_STILL_RUNNING, 1.milliseconds)
        val count = counter.read()

        val timing = count.timing("second match")
        assertEquals(count, AutotestAiDecisionCounter.Count.fromTiming(timing))
        assertEquals(1, timing.values["previous_still_runningCount"])
        assertEquals(2, (count + count).of(AiDecisionOutcome.DECIDED))
        assertEquals(2, (count + AutotestAiDecisionCounter.Count.NONE + count).anomalies)
        assertNull(AutotestAiDecisionCounter.Count.fromTiming(AutotestTiming("second match", mapOf("decidedCount" to 1L))))
    }
}
