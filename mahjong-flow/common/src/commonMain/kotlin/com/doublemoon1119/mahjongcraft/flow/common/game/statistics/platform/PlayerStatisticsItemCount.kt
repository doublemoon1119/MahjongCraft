package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 一個玩家統計項目的累計。
 *
 * @property total 符合的局數、對局數或和牌次數，或數值合計。
 * @property base 全部局數、全部對局數，或列入的和牌次數。
 */
@MahjongCraftPlatformApi
data class PlayerStatisticsItemCount(val total: Long, val base: Long) {
    init {
        require(base > 0L) { "A statistics item must have a positive base" }
    }

    /** 比例或平均值。 */
    val value: Double get() = total.toDouble() / base
}
