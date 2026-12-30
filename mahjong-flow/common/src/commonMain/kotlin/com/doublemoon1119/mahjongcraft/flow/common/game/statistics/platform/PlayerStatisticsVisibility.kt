package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/** 其他玩家能不能查看一位玩家的對局數據。 */
@MahjongCraftPlatformApi
enum class PlayerStatisticsVisibility {
    /** 只有玩家自己。 */
    ONLY_SELF,

    /** 所有玩家。 */
    PUBLIC,
}
