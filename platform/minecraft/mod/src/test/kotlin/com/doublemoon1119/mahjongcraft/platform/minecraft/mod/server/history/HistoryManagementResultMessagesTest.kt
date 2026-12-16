package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryArchiveStatus
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusDto
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證牌譜管理結果轉成網路與指令文字時的對應。 */
class HistoryManagementResultMessagesTest {
    /** 每個保存狀態都轉成同名的網路值。 */
    @Test
    fun `every status maps to the transfer value of the same name`() {
        HistoryArchiveStatus.entries.forEach { status -> assertEquals(HistoryArchiveStatusDto.valueOf(status.name), status.toDto()) }
        assertEquals(HistoryArchiveStatusDto.entries.size, HistoryArchiveStatus.entries.size)
    }
}
