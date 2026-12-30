package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證個人戰績資料庫在存檔中的位置。 */
class StatisticsDatabasePathTest {
    /** 每個存檔使用自己根目錄下的資料庫。 */
    @Test
    fun `database path belongs to save root`() {
        val save = Path.of("first-save")

        assertEquals(save.resolve("mahjongcraft/statistics.sqlite"), StatisticsDatabasePath.resolve(save))
        assertEquals("mahjongcraft/statistics.sqlite", StatisticsDatabasePath.displayPath)
    }
}
