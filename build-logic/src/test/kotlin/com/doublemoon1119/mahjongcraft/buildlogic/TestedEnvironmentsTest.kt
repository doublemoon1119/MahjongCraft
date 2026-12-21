package com.doublemoon1119.mahjongcraft.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證哪些測試任務屬於一個 Kotlin 目標。 */
class TestedEnvironmentsTest {
    /** 以目標名稱開頭、後面接大寫字母的任務屬於那個目標；名稱只是剛好以相同字母開頭的任務不算。 */
    @Test
    fun `matches test tasks by target name`() {
        val tasks = listOf("jvmTest", "wasmJsNodeTest", "wasmJsTest", "updateFormatContracts", "jvmarkTest", "jvm")

        assertEquals(listOf("jvmTest"), tasks.filter { isTestOf(it, "jvm") })
        assertEquals(listOf("wasmJsNodeTest", "wasmJsTest"), tasks.filter { isTestOf(it, "wasmJs") })
    }
}
