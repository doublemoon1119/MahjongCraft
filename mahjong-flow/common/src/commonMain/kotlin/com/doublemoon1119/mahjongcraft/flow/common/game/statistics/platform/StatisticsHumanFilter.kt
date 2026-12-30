package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/** 對局數據依開局時的真人玩家人數篩選對局。 */
@MahjongCraftPlatformApi
enum class StatisticsHumanFilter {
    /** 所有對局。 */
    ALL,

    /** 至少有兩位真人玩家的對局。 */
    WITH_OTHER_PLAYERS,

    /** 沒有 AI 玩家的對局。 */
    HUMANS_ONLY,
}
