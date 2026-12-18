package com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange

/**
 * 將規則選擇選項 ID 綁定到顯示名稱的翻譯 key。名稱顯示在決策面板的選項卡片上。
 *
 * @property id 登記項目的穩定識別碼。
 * @property translationKey 對應顯示文字的翻譯 key。
 * @property previewTileRange 選項卡片上方展示的一段牌面，例如定缺選項的花色。有值時取代規則展示的牌。
 */
data class RuleDecisionDisplayNameDefinition(
    val id: String,
    val translationKey: String,
    val previewTileRange: TileFaceRange? = null,
)
