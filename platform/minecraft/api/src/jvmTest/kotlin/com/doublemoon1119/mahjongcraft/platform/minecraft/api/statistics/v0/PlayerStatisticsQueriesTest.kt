package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證累計對局數據的查詢只使用目前世界的讀取方式。 */
class PlayerStatisticsQueriesTest {
    /** 沒有開啟的世界時立即以 null 回答；解除舊的讀取方式不影響新的。 */
    @Test
    fun `queries use the installed source only`() {
        val answers = mutableListOf<List<PlayerStatisticsTotals>?>()
        val old = PlayerStatisticsTotalsSource { _, _ -> error("The old source is replaced") }
        val current = PlayerStatisticsTotalsSource { _, callback -> callback.onTotals(emptyList()) }

        PlayerStatisticsQueries.readTotals(Uuid.random(), answers::add)
        PlayerStatisticsQueries.install(old)
        PlayerStatisticsQueries.install(current)
        PlayerStatisticsQueries.clear(old)
        PlayerStatisticsQueries.readTotals(Uuid.random(), answers::add)
        PlayerStatisticsQueries.clear(current)
        PlayerStatisticsQueries.readTotals(Uuid.random(), answers::add)

        assertEquals(listOf(null, emptyList(), null), answers)
    }

    /** 安裝與解除對 Java 不可見。 */
    @Test
    fun `installing is hidden from Java`() {
        val lifecycle = PlayerStatisticsQueries::class.java.declaredMethods.filter { it.name.startsWith("install") || it.name.startsWith("clear") }

        assertEquals(2, lifecycle.size)
        assertTrue(lifecycle.all { it.isSynthetic })
    }
}
