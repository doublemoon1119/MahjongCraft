package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證牌譜儲存的 logger 名稱與 mod 其他 logger 一致。 */
class HistoryLoggingTest {
    /** 同一個類別用兩種方式建立的 logger 名稱相同。 */
    @Test
    fun `history logger uses the mod logger name`() {
        assertEquals(mahjongCraftLogger(SqliteHistoryDatabase::class).name, historyLogger(SqliteHistoryDatabase::class).name)
    }
}
