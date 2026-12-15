package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證牌譜資料庫在存檔中的位置。 */
class HistoryDatabasePathTest {
    /** 同一存檔不論遊戲維度，都只使用存檔根目錄下的資料庫。 */
    @Test
    fun `database path belongs to save root`() {
        val firstSave = Path.of("first-save")
        val secondSave = Path.of("second-save")

        assertEquals(firstSave.resolve("mahjongcraft/history.sqlite"), HistoryDatabasePath.resolve(firstSave))
        assertEquals(secondSave.resolve("mahjongcraft/history.sqlite"), HistoryDatabasePath.resolve(secondSave))
    }
}
