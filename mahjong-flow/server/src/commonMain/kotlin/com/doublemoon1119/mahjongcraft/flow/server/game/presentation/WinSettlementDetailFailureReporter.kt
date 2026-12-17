package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import kotlin.uuid.Uuid

/** 回報規則的和牌詳情解析失敗。失敗已隔離，對局照常結算，只有詳情改用空清單。 */
fun interface WinSettlementDetailFailureReporter {
    /**
     * 回報一次詳情解析失敗。
     *
     * @param ruleModuleId 詳情解析器所屬規則。
     * @param winnerId 解析失敗的贏家。特殊結果的詳情不分贏家時為 null。
     * @param cause 解析或回傳欄位驗證的失敗原因。
     */
    fun detailsFailed(ruleModuleId: String, winnerId: Uuid?, cause: Throwable)

    /** [NONE] 所在的伴生物件。 */
    companion object {
        /** 不記錄失敗的回報器。 */
        val NONE: WinSettlementDetailFailureReporter = WinSettlementDetailFailureReporter { _, _, _ -> }
    }
}
