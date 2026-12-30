package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 一位玩家可以顯示的徽章與釘選的順序。
 *
 * @property earned 取得的徽章，見 [limit]。
 * @property pinnedIds 釘選的進度識別碼，依玩家排列的順序。包含其他規則的徽章。
 */
@Serializable
data class StatisticsBadgesPayload(
    val earned: List<StatisticsBadge>,
    val pinnedIds: List<String>,
) {
    /** 徽章的排列與上限。 */
    companion object {
        /** 一次最多傳送的徽章數。 */
        const val MAX_BADGES: Int = 128

        /** 一次最多傳送的徽章大小，以 JSON 的位元組計算。資料包的文字與圖示可以很長，超過時略過放不下的徽章。 */
        const val MAX_BADGE_BYTES: Int = 64 * 1024

        /** 最多可以釘選的徽章數，全部規則合計。 */
        const val MAX_PINNED: Int = 64

        /** 進度識別碼的長度上限。 */
        const val MAX_ID_LENGTH: Int = 128

        /**
         * 只保留可以傳送的數量與大小。
         *
         * @param badges 依顯示順序排列的徽章。
         * @return 放得下的徽章，順序不變。
         */
        fun limit(badges: List<StatisticsBadge>): List<StatisticsBadge> {
            var remaining = MAX_BADGE_BYTES
            return badges.filter { badge ->
                val size = Json.encodeToString(StatisticsBadge.serializer(), badge).encodeToByteArray().size
                (size <= remaining).also { fits -> if (fits) remaining -= size }
            }.take(MAX_BADGES)
        }

        /**
         * 排列徽章：釘選的在前並依釘選的順序，接著是查詢的規則，最後是不分規則的。沒有釘選的先依種類、再由最近取得的開始排列。
         *
         * @param badges 取得的徽章。
         * @param pinnedIds 釘選的進度識別碼，依玩家排列的順序。
         * @return 依顯示順序排列的徽章。
         */
        fun arrange(badges: List<StatisticsBadge>, pinnedIds: List<String>): List<StatisticsBadge> {
            val pinnedOrder = pinnedIds.withIndex().associate { (index, id) -> id to index }
            return badges.sortedWith(
                comparator = compareBy<StatisticsBadge> { pinnedOrder[it.id] ?: Int.MAX_VALUE }
                    .thenBy { !it.isRuleSpecific }
                    .thenBy { it.kind }
                    .thenByDescending { it.earnedAtEpochMillis ?: Long.MIN_VALUE }
                    .thenBy { it.id },
            )
        }
    }
}
