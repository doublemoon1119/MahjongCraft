package com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange

/**
 * 將規則選擇選項 ID 綁定到顯示名稱的翻譯 key。名稱顯示在決策面板的選項卡片上。
 *
 * @property id 登記項目的穩定識別碼。
 * @property translationKey 對應顯示文字的翻譯 key。
 * @property previewTileRange 選項卡片上方展示的一段牌面，例如定缺選項的花色。有值時取代規則展示的牌。
 * @property descriptionTranslationKey 步驟說明的翻譯 key，滑鼠移到這個步驟的卡片上時顯示在提示框，例如定缺要選什麼、選了會怎樣。
 *   只對步驟 ID 有作用；為 null 時卡片沒有提示框。
 */
data class RuleDecisionDisplayNameDefinition(
    val id: String,
    val translationKey: String,
    val previewTileRange: TileFaceRange? = null,
    val descriptionTranslationKey: String? = null,
)
