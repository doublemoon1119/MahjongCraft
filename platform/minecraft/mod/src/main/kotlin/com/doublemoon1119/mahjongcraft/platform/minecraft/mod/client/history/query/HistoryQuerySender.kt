package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto

/** 將歷史查詢 DTO 交給平台網路實作的窄介面。 */
interface HistoryQuerySender {
    /**
     * 傳送已包含唯一配對識別碼的歷史清單要求。
     *
     * @param request 要傳送的歷史清單要求。
     */
    fun sendList(request: HistoryListRequestDto)

    /**
     * 傳送已包含唯一配對識別碼的單場摘要要求。
     *
     * @param request 要傳送的單場摘要要求。
     */
    fun sendSummary(request: HistorySummaryRequestDto)

    /**
     * 傳送已包含唯一配對識別碼的歷史規則設定要求。
     *
     * @param request 要傳送的規則設定要求。
     */
    fun sendRuleSettings(request: HistoryRuleSettingsRequestDto)

    /**
     * 傳送單局事件頁要求。
     *
     * @param request 已具備配對識別碼的事件頁要求。
     */
    fun sendRoundEvents(request: HistoryRoundEventsRequestDto)

    /**
     * 傳送單局桌況要求。
     *
     * @param request 已具備配對識別碼的桌況要求。
     */
    fun sendRoundState(request: HistoryRoundStateRequestDto)
}
