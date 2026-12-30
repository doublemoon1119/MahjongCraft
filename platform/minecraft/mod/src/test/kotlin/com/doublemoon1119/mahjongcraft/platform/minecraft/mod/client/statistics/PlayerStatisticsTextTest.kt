package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsItemDto
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證對局數據數字的格式。 */
class PlayerStatisticsTextTest {
    /** 比例顯示一位小數，平均順位顯示兩位小數，沒有數值時顯示橫線。 */
    @Test
    fun `numbers use a fixed precision`() {
        assertEquals("0.0%", PlayerStatisticsText.percent(0.0))
        assertEquals("33.3%", PlayerStatisticsText.percent(1.0 / 3))
        assertEquals("100.0%", PlayerStatisticsText.percent(1.0))
        assertEquals("—", PlayerStatisticsText.percent(null))
        assertEquals("2.40", PlayerStatisticsText.averageRank(2.4))
        assertEquals("—", PlayerStatisticsText.averageRank(null))
    }

    /** 比例項目顯示百分比，平均項目依規則指定的小數位數，還沒有次數時顯示橫線。 */
    @Test
    fun `items use the format their rule chose`() {
        assertEquals("25.0%", PlayerStatisticsText.item(PlayerStatisticsItemDto("test:share", isShare = true, total = 1, base = 4), fractionDigits = 0))
        assertEquals("6667", PlayerStatisticsText.item(PlayerStatisticsItemDto("test:points", isShare = false, total = 20_000, base = 3), fractionDigits = 0))
        assertEquals("8.5", PlayerStatisticsText.item(PlayerStatisticsItemDto("test:turn", isShare = false, total = 17, base = 2), fractionDigits = 1))
        assertEquals("—", PlayerStatisticsText.item(PlayerStatisticsItemDto("test:turn", isShare = false, total = 0, base = 0), fractionDigits = 1))
    }
}
