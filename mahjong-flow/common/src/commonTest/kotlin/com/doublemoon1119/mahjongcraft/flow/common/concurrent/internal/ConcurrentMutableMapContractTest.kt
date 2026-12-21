package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證 [concurrentMutableMap] 在各平台的共同約定。 */
class ConcurrentMutableMapContractTest {
    /** 走訪鍵、值與項目的途中都可以移除或加入內容，走訪開始時就有、沒有被移除的鍵都會走到一次。 */
    @Test
    fun `content can change while it is walked`() {
        val walks: List<(MutableMap<Int, String>, (Int) -> Unit) -> Unit> = listOf(
            { map, visit -> map.keys.forEach(visit) },
            { map, visit -> map.values.forEach { visit(it.toInt()) } },
            { map, visit -> map.entries.forEach { visit(it.key) } },
        )
        walks.forEach { walk ->
            val map = filledMap()
            val visited = mutableListOf<Int>()

            walk(map) { key ->
                if (key < KEYS) visited += key
                map.remove(key)
                if (key < KEYS) map[key + KEYS] = (key + KEYS).toString()
            }

            assertEquals((0 until KEYS).toList(), visited.sorted())
            assertTrue((0 until KEYS).none { it in map })
        }
    }

    /** 透過走訪移除或改值時，作用在 Map 本身。 */
    @Test
    fun `changes through a walk reach the map`() {
        val map = filledMap()

        val entries = map.entries.iterator()
        entries.forEach { entry -> if (entry.key % 2 == 0) entries.remove() else entry.setValue("odd") }

        assertEquals((0 until KEYS).filter { it % 2 == 1 }.associateWith { "odd" }, map.toMap())
        assertTrue(map.keys.removeAll { it > 1 })
        assertEquals<Map<Int, String>>(mapOf(1 to "odd"), map)
    }

    /** 單一鍵的操作傳回先前的值。 */
    @Test
    fun `single key operations return the previous value`() {
        val map = concurrentMutableMap<Int, String>()

        assertNull(map.put(1, "a"))
        assertEquals("a", map.put(1, "b"))
        assertEquals("b", map.remove(1))
        assertNull(map.remove(1))
        assertFalse(1 in map)
        map[2] = "c"
        map.clear()
        assertTrue(map.isEmpty())
    }

    /**
     * 每個鍵的值都是它的文字。
     *
     * @return 有 [KEYS] 個鍵的 Map。
     */
    private fun filledMap(): MutableMap<Int, String> = concurrentMutableMap<Int, String>().also { map -> repeat(KEYS) { map[it] = it.toString() } }

    /** 測試規模。 */
    private companion object {
        /** 鍵的數量。 */
        const val KEYS = 40
    }
}
