package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.uuid.Uuid

/**
 * 開發工具接收「一場被移除的對局已清除」的監聽，例如確認回房或中止之後確實執行了清除。
 *
 * - 在伺服器執行緒、清除的每一項都執行之後呼叫，包括有項目失敗時。
 * - 丟出的例外由呼叫端記錄，不影響清除。
 */
fun interface RemovedMatchClearListener {
    /**
     * 一場被移除的對局已清除。
     *
     * @param venueId 場地。
     * @param matchId 被移除的場次。
     */
    fun cleared(venueId: Uuid, matchId: Uuid)
}
