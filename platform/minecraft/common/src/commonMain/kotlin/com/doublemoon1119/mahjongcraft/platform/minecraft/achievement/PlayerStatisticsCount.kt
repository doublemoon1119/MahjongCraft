package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals

/**
 * 「對局數據」進度條件可以使用、每個規則都有的次數。
 *
 * @property serializedName 進度資料中的名稱。
 * @property read 由累計取得次數。
 */
enum class PlayerStatisticsCount(val serializedName: String, val read: (PlayerStatisticsTotals) -> Int) {
    /** 對局數。 */
    MATCHES("matches", PlayerStatisticsTotals::matchCount),

    /** 局數。 */
    ROUNDS("rounds", PlayerStatisticsTotals::roundCount),

    /** 和牌的局數。 */
    WON_ROUNDS("won_rounds", PlayerStatisticsTotals::wonRoundCount),

    /** 有自摸和牌的局數。 */
    SELF_DRAWN_ROUNDS("self_drawn_rounds", PlayerStatisticsTotals::selfDrawnRoundCount),

    /** 放銃的局數。 */
    DEALT_IN_ROUNDS("dealt_in_rounds", PlayerStatisticsTotals::dealtInRoundCount),
    ;

    /** 依名稱查詢。 */
    companion object {
        /**
         * 查詢進度資料中的名稱。
         *
         * @param name 名稱。
         * @return 對應的次數。
         * @throws IllegalArgumentException 沒有這個名稱時。
         */
        fun of(name: String): PlayerStatisticsCount = requireNotNull(entries.find { it.serializedName == name }) {
            "Unknown player statistics count $name; expected one of ${entries.joinToString { it.serializedName }}"
        }
    }
}
