package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryArchiveStatus
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys

/** 將管理工作狀態映射為查詢錯誤碼，保留 session 改變不可回覆的差異。 */
internal fun HistoryManagementResult<*>.queryErrorCode(): HistoryQueryErrorCodeDto? = when (this) {
    is HistoryManagementResult.Busy -> HistoryQueryErrorCodeDto.BUSY
    is HistoryManagementResult.Disconnected, HistoryManagementResult.SessionChanged -> HistoryQueryErrorCodeDto.DISCONNECTED
    is HistoryManagementResult.Failed -> HistoryQueryErrorCodeDto.NOT_AVAILABLE
    is HistoryManagementResult.Success -> null
}

/** 將管理工作狀態映射為指令本地化鍵，成功與 session 改變由操作自行處理。 */
internal fun HistoryManagementResult<*>.commandErrorKey(): String? = when (this) {
    is HistoryManagementResult.Busy -> MinecraftConfigCommandKeys.HISTORY_MANAGEMENT_BUSY
    is HistoryManagementResult.Disconnected -> MinecraftConfigCommandKeys.HISTORY_MANAGEMENT_DISCONNECTED
    is HistoryManagementResult.Failed -> MinecraftConfigCommandKeys.HISTORY_MANAGEMENT_FAILED
    is HistoryManagementResult.SessionChanged, is HistoryManagementResult.Success -> null
}

/** 將保存狀態轉成網路傳輸用的值。 */
internal fun HistoryArchiveStatus.toDto(): HistoryArchiveStatusDto = when (this) {
    HistoryArchiveStatus.SAVED -> HistoryArchiveStatusDto.SAVED
    HistoryArchiveStatus.PENDING -> HistoryArchiveStatusDto.PENDING
    HistoryArchiveStatus.EXCLUDED -> HistoryArchiveStatusDto.EXCLUDED
    HistoryArchiveStatus.DISABLED -> HistoryArchiveStatusDto.DISABLED
    HistoryArchiveStatus.FAILED -> HistoryArchiveStatusDto.FAILED
    HistoryArchiveStatus.MISSING -> HistoryArchiveStatusDto.MISSING
    HistoryArchiveStatus.DENIED -> HistoryArchiveStatusDto.DENIED
}
