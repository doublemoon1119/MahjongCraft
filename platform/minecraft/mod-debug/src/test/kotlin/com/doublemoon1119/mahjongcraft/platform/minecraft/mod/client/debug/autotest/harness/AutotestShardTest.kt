package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.autotestClientSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutotestShardTest {
    /** 步驟的物件用到遊戲的登錄表，建立前要先啟動。 */
    @BeforeTest
    fun bootstrap() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    @Test
    fun `a shard is read from its index and count`() {
        assertEquals(AutotestShard(index = 2, count = 3), AutotestShard.parse(" 2/3 "))
        assertNull(AutotestShard.parse(null), "No property means no split")
        assertNull(AutotestShard.parse("  "), "A blank property means no split")
    }

    @Test
    fun `a malformed or impossible shard is refused`() {
        listOf("1", "a/2", "1/2/3", "/2", "0/2", "3/2", "1/0").forEach { value ->
            assertFailsWith<IllegalArgumentException>("value '$value'") { AutotestShard.parse(value) }
        }
    }

    @Test
    fun `a required step goes with every step that needs it and counts once per shard`() {
        val steps = listOf(
            step("alone", seconds = 40),
            step("table", seconds = 10),
            step("long", seconds = 50, "table"),
            step("short", seconds = 5, "table"),
            step("middle", seconds = 20, "table"),
        )
        val parts = AutotestShard.assign(steps, count = 2)
        assertEquals(listOf("table", "long", "short"), parts[0], "The first shard keeps the order of the steps")
        assertEquals(listOf("alone", "table", "middle"), parts[1], "The second shard has its own table")
    }

    @Test
    fun `a required step brings the steps it needs itself`() {
        val steps = listOf(step("first", seconds = 1), step("second", seconds = 1, "first"), step("third", seconds = 1, "second"), step("other", seconds = 9))
        assertEquals(listOf("first", "second", "third"), AutotestShard(index = 2, count = 2).select(steps))
    }

    @Test
    fun `a step cannot need a missing or later step`() {
        assertFailsWith<IllegalArgumentException>("missing") { AutotestShard.assign(listOf(step("a", seconds = 1, "b")), count = 1) }
        assertFailsWith<IllegalArgumentException>("later") { AutotestShard.assign(listOf(step("a", seconds = 1, "b"), step("b", seconds = 1)), count = 1) }
    }

    @Test
    fun `every client step runs in exactly one shard whatever the number of shards`() {
        AutotestTickMode.entries.forEach { mode ->
            val steps = autotestClientSteps.map { AutotestShard.Step(it.id, it.requires, AutotestStepDurations.seconds(it.id, mode)) }
            val required = steps.flatMap { it.requires }.toSet()
            for (count in 1..MAX_COUNT) {
                val parts = AutotestShard.assign(steps, count)
                assertEquals(count, parts.size, "$mode $count: number of shards")
                steps.forEach { step ->
                    val runs = parts.count { step.id in it }
                    assertTrue(if (step.id in required) runs >= 1 else runs == 1, "$mode $count: ${step.id} runs in $runs shard(s)")
                }
                parts.forEach { part ->
                    assertEquals(steps.map { it.id }.filter { it in part }, part, "$mode $count: the order stays")
                    steps.filter { it.id in part }.forEach { assertTrue(part.containsAll(it.requires), "$mode $count: ${it.id} has what it needs") }
                }
            }
        }
    }

    @Test
    fun `every listed duration belongs to a client step`() {
        val ids = autotestClientSteps.map { it.id }.toSet()
        assertEquals(emptySet(), AutotestStepDurations.listedIds - ids, "Durations of steps that do not exist")
    }

    private fun step(id: String, seconds: Int, vararg requires: String) = AutotestShard.Step(id = id, requires = requires.toSet(), seconds = seconds)

    private companion object {
        /** 檢查到的最多份數。 */
        const val MAX_COUNT = 6
    }
}
