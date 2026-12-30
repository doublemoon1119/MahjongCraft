package com.doublemoon1119.mahjongcraft.flow.api.statistics.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.jvm.JvmSynthetic

/**
 * 一個規則登記的統計項目在全部對局的累計。比例與平均為 [total] 除以 [base]。
 *
 * @property total 符合的局數、對局數或和牌次數，或各次和牌的數值合計。
 * @property base 全部局數、全部對局數，或列入的和牌次數。至少為 1。
 */
class PlayerStatisticsItemTotal private constructor(
    val total: Long,
    val base: Long,
) {
    /** MahjongCraft 內部建立累計的入口。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 建立一個項目的累計。
         *
         * @param total 符合的次數或數值合計。
         * @param base 計算比例或平均的次數。
         * @return 項目的累計。
         */
        @JvmSynthetic
        fun create(total: Long, base: Long): PlayerStatisticsItemTotal = PlayerStatisticsItemTotal(total, base)
    }
}
