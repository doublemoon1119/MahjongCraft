package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

/**
 * 一個規則累計次數的和牌條目，例如日麻的役種。同一次和牌的相同條目算一次。
 *
 * @property detailFieldId 列出這些條目的和牌詳情欄位 ID。顯示名稱沿用這個欄位的結算文字。
 * @property excludedEntryIds 不累計的條目 ID，例如不是役種的寶牌。
 */
data class StatisticsWinPatterns(
    val detailFieldId: String,
    val excludedEntryIds: Set<String> = emptySet(),
)
