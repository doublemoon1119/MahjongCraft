package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.support

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** [DebugRandomness] 固定時每次得到相同的內容，沒有固定時每次不同。 */
class DebugRandomnessTest {
    @AfterTest
    fun release() = DebugRandomness.release()

    @Test
    fun `fixing a label again repeats the same contents in the same order`() {
        assertEquals(contents("step"), contents("step"))
    }

    @Test
    fun `contents differ within a label and between labels`() {
        val seeds = listOf("one", "two").flatMap { label ->
            DebugRandomness.fix(label)
            List(3) { DebugRandomness.matchSeed() }
        }
        assertEquals(seeds.size, seeds.toSet().size)
    }

    @Test
    fun `neither other randomness nor more attempts move the seeds of the next start`() {
        DebugRandomness.fix("step")
        val expected = List(2) { startSeeds(attempts = 1) }
        DebugRandomness.fix("step")
        DebugRandomness.random()
        DebugRandomness.matchSeed()
        val first = startSeeds(attempts = 5)
        assertEquals(expected, listOf(first.take(1), startSeeds(attempts = 1)))
        assertEquals(first.size, first.toSet().size)
    }

    @Test
    fun `contents are new each time when nothing is fixed`() {
        assertNull(DebugRandomness.fixedStartSeeds())
        assertNotEquals(DebugRandomness.matchSeed(), DebugRandomness.matchSeed())
    }

    /**
     * 下一次開局的候選種子。
     *
     * @param attempts 嘗試幾個候選。
     * @return 依序的候選。
     */
    private fun startSeeds(attempts: Int): List<MatchSeed> = checkNotNull(DebugRandomness.fixedStartSeeds()).take(attempts).toList()

    /**
     * 固定標籤後依序取用的內容。
     *
     * @param label 標籤。
     * @return 兩個對局種子與兩個亂數。
     */
    private fun contents(label: String): List<Any> {
        DebugRandomness.fix(label)
        return List(2) { DebugRandomness.matchSeed() } + List(2) { DebugRandomness.random().nextLong() }
    }
}
