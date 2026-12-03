package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** 驗證分段計時的累計、次數、其餘時間與失敗時的計時。 */
class AutotestPhaseTimerTest {
    /** 同一段的時間與次數累加；不在任何一段的時間記為其餘時間；段落拋出例外時已經過的時間照樣計入。 */
    @Test
    fun `phases accumulate time and count, and the rest is other`() = runBlocking {
        val clock = TestTimeSource()
        val timer = AutotestPhaseTimer("replay", clock)

        timer.measure("page") { clock += 100.milliseconds }
        clock += 30.milliseconds
        timer.measure("page") { clock += 50.milliseconds }
        assertFailsWith<IllegalStateException> {
            timer.measure("screenshot") {
                clock += 20.milliseconds
                error("capture failed")
            }
        }

        assertEquals(
            expected = mapOf(
                "totalMillis" to 200L,
                "pageMillis" to 150L,
                "pageCount" to 2L,
                "screenshotMillis" to 20L,
                "screenshotCount" to 1L,
                "otherMillis" to 30L,
            ),
            actual = timer.timing().values,
        )
    }
}
