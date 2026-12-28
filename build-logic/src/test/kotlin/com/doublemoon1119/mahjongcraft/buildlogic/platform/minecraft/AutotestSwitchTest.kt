package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證 `mahjongcraftAutotest` 的開關判定與 debug 模組讀取系統屬性時相同。 */
class AutotestSwitchTest {
    /** 沒有設定、空白與 false（不分大小寫）都不開啟自動測試。 */
    @Test
    fun `missing, blank and false values leave the tests off`() {
        listOf(null, "", "  ", "false", "FALSE", " False ").forEach { value ->
            assertFalse(isAutotestEnabled(value), "value '$value'")
        }
    }

    /** true、all 與步驟清單都開啟自動測試。 */
    @Test
    fun `true, all and step lists turn the tests on`() {
        listOf("true", "TRUE", "all", "table,replay", "world").forEach { value ->
            assertTrue(isAutotestEnabled(value), "value '$value'")
        }
    }

    /** 第幾份必須在總份數之內，格式不對的值不接受。 */
    @Test
    fun `a shard needs an index within its count`() {
        listOf("1/1", "1/2", "2/2", "3/6").forEach { value -> assertTrue(isAutotestShard(value), "value '$value'") }
        listOf("", "1", "0/2", "3/2", "1/0", "a/2", "1/2/3", "-1/2").forEach { value -> assertFalse(isAutotestShard(value), "value '$value'") }
    }
}
