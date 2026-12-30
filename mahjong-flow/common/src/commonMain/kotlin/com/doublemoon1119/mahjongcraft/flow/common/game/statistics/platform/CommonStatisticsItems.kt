package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsActionType
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 所有規則共同的玩家統計項目。 */
@MahjongCraftPlatformApi
object CommonStatisticsItems {
    /** 鳴牌率：吃、碰或明槓過的局數占全部局數的比例。暗槓與加槓不算。 */
    val CALL_RATE: String = MahjongCraftMetadata.id("statistics/call_rate")

    /** 平均和牌巡數。 */
    val WIN_TURN: String = MahjongCraftMetadata.id("statistics/win_turn")

    /** 依顯示順序排列的項目。 */
    val ALL: List<PlayerStatisticsItem> = listOf(
        PlayerStatisticsItem.RoundShare(CALL_RATE) { it.type in CALLS },
        PlayerStatisticsItem.WinAverage(WIN_TURN) { it.turn },
    )

    /** 算作鳴牌的動作。 */
    private val CALLS = setOf(StatisticsActionType.CHI, StatisticsActionType.PON, StatisticsActionType.OPEN_KAN)
}
