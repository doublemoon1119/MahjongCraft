package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** [AfterInstallActions] 在裝好之前排入的動作等到裝好才執行，之後排入的立刻執行，每個動作只執行一次。 */
class AfterInstallActionsTest {
    /** 裝好之前排入的依順序在標記時執行，再標記不重複；之後排入的立刻執行。 */
    @Test
    fun `actions run once, after installation`() {
        val actions = AfterInstallActions()
        val ran = mutableListOf<String>()
        actions.run { ran += "first" }
        actions.run { ran += "second" }
        assertEquals(emptyList(), ran)

        actions.markInstalled()
        assertEquals(listOf("first", "second"), ran)
        actions.markInstalled()
        assertEquals(listOf("first", "second"), ran)

        actions.run { ran += "late" }
        assertEquals(listOf("first", "second", "late"), ran)
    }

    /** 一個排入的動作丟錯時，其餘動作照樣執行，標記最後丟出第一個錯誤，其餘附在它上面。 */
    @Test
    fun `a failing action does not skip the others`() {
        val actions = AfterInstallActions()
        val ran = mutableListOf<String>()
        val first = IllegalStateException("first")
        val second = IllegalStateException("second")
        actions.run { throw first }
        actions.run { ran += "middle" }
        actions.run { throw second }

        val thrown = assertFailsWith<IllegalStateException> { actions.markInstalled() }

        assertSame(first, thrown)
        assertEquals(listOf<Throwable>(second), thrown.suppressed.toList())
        assertEquals(listOf("middle"), ran)
    }
}
