package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/** 玩家統計項目的累計方式。合計除以次數得到顯示的數值。 */
@MahjongCraftPlatformApi
enum class PlayerStatisticsItemKind {
    /** 符合的局數除以全部局數。 */
    ROUND_SHARE,

    /** 各次和牌的數值合計除以和牌次數。 */
    WIN_AVERAGE,

    /** 符合的和牌次數。合計就是次數，不計算比例或平均，也不顯示。 */
    WIN_COUNT,

    /** 符合的對局數除以全部對局數。 */
    MATCH_SHARE,
}
