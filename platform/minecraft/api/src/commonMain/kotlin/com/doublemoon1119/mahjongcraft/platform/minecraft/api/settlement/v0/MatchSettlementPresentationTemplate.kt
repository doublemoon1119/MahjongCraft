package com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0

import com.doublemoon1119.mahjongcraft.logic.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftResourceIds

/**
 * 第三方可調整的受控終局面板模板。
 *
 * @property key 完整 namespaced template key。
 * @property titleTranslationKey 面板標題翻譯 key。
 * @property backgroundArgb 背景 ARGB。
 * @property titleRgb 標題 RGB。
 * @property rankRgb 一般名次 RGB。
 * @property championRgb 第一名 RGB。
 * @property scoreRgb 沒有作用，終局面板不顯示點數。
 * @property revealOrder 逐名揭曉順序。
 * @property rowRevealIntervalTicks 兩列揭曉起點的間隔。
 * @property readingTicks 全部揭曉後的閱讀時間。
 * @property rowSoundId 一般名次揭曉聲音 resource ID。
 * @property championSoundId 第一名揭曉聲音 resource ID。
 */
data class MatchSettlementPresentationTemplate(
    val key: String,
    val titleTranslationKey: String,
    val backgroundArgb: Int = 0xB8000000.toInt(),
    val titleRgb: Int = 0xFFD37A,
    val rankRgb: Int = 0xFFD86A,
    val championRgb: Int = 0xFFD65A,
    @RemoveIn("0.5.0", "Remove it; it has no effect.")
    @Deprecated("Has no effect: the match settlement panel shows no scores.")
    val scoreRgb: Int = 0xFFF3C4,
    val revealOrder: MatchSettlementRevealOrder = MatchSettlementRevealOrder.LAST_TO_FIRST,
    val rowRevealIntervalTicks: Int = 12,
    val readingTicks: Int = 100,
    val rowSoundId: String = "mahjongcraft:match_settlement.row_reveal",
    val championSoundId: String = "mahjongcraft:match_settlement.champion_reveal",
) {
    init {
        NamespacedId.requireValid(key) { "Match settlement template key must be namespaced: $key" }
        require(titleTranslationKey.isNotBlank())
        require(rowRevealIntervalTicks in 1..100 && readingTicks in 20..1200)
        MinecraftResourceIds.requireValid(rowSoundId) { "Invalid match settlement row sound ID: $rowSoundId" }
        MinecraftResourceIds.requireValid(championSoundId) { "Invalid match settlement champion sound ID: $championSoundId" }
    }
}
