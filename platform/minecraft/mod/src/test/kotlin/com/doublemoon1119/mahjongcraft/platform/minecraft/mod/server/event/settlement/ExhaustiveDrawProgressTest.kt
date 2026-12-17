package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** [ExhaustiveDrawProgress] 把演出的進度換成結果的測試。 */
class ExhaustiveDrawProgressTest {
    /** 佇列沒有接受時是被拒絕，接受之後沒有開始或確認過局時是還沒開始。 */
    @Test
    fun `progress before the round check is refused or not started`() {
        val progress = ExhaustiveDrawProgress()
        assertEquals(ExhaustiveDrawOutcome.Refused, progress.outcome())

        progress.accepted = true
        assertEquals(ExhaustiveDrawOutcome.NotStarted, progress.outcome())
    }

    /** 略過時記下是否因為局已前進，以及前進到哪一局；佇列造成的略過沒有局。 */
    @Test
    fun `a skip records whether the round moved on`() {
        val queueSkip = ExhaustiveDrawProgress().apply {
            accepted = true
            skipped = true
        }
        assertEquals(ExhaustiveDrawOutcome.Skipped(stale = false, currentRoundSerial = null), queueSkip.outcome())

        val stale = ExhaustiveDrawProgress().apply {
            accepted = true
            stale = true
            staleRoundSerial = 4
            skipped = true
        }
        assertEquals(ExhaustiveDrawOutcome.Skipped(stale = true, currentRoundSerial = 4), stale.outcome())
    }

    /** 確認過局之後的結果優先於其他進度。 */
    @Test
    fun `a ran outcome wins over the earlier progress`() {
        val ran = ExhaustiveDrawOutcome.Ran(captured = true, preparationFailure = null, prepared = true, revealed = null, staged = true, failure = null)
        val progress = ExhaustiveDrawProgress().apply {
            accepted = true
            this.ran = ran
        }
        assertSame(ran, progress.outcome())
    }
}
