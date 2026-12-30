package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一位玩家的一次和牌，用來選出最大的和牌與累計和牌條目。
 *
 * @property playerId 和牌的玩家。
 * @property patternIds 列入次數統計的和牌條目 ID，例如日麻的役種。
 * @property hand 和牌的大小、牌面與詳情。
 */
@MahjongCraftPlatformApi
data class StatisticsWinRecord(
    val playerId: Uuid,
    val patternIds: Set<String>,
    val hand: StatisticsWonHand,
)
