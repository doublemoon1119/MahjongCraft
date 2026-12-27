package com.doublemoon1119.mahjongcraft.platform.minecraft.text

/**
 * 規則選擇的一個選項。
 *
 * @property token 指令中代表這個選項的文字。
 * @property optionId 選項的完整 ID，用來查詢選項名稱。
 */
data class RuleDecisionOption(
    val token: String,
    val optionId: String,
)
