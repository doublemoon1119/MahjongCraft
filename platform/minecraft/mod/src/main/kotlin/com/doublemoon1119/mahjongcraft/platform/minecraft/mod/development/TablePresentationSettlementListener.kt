package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.uuid.Uuid

/** 開發工具接收呈現工作結算的通知，例如確認工作結束時忙碌標記已釋放、本體丟出了什麼。 */
fun interface TablePresentationSettlementListener {
    /**
     * 一份呈現工作已結算，忙碌標記已釋放。在結算的執行緒上呼叫。
     *
     * @param venueId 工作所屬場地。
     * @param matchId 工作所屬場次。
     * @param operation 工作名稱。
     * @param failure 工作本體丟出的例外，包括取消。本體正常結束、略過、沒有開始或沒有被接受時為 null。
     */
    fun onSettled(venueId: Uuid, matchId: Uuid, operation: String, failure: Throwable?)
}
