package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.uuid.Uuid

/**
 * 對局呈現工作在主執行緒確認所屬場次之前的等待點，例如開發工具暫停指定的工作，讓主執行緒先處理其他工作，再放行並觀察結果。
 *
 * 等待期間只掛起這份工作，不占用主執行緒。
 */
fun interface TablePresentationHold {
    /**
     * 等到這份工作可以繼續。
     *
     * @param venueId 工作所屬場地。
     * @param matchId 工作所屬場次。
     * @param operation 工作名稱。
     */
    suspend fun await(venueId: Uuid, matchId: Uuid, operation: String)
}
