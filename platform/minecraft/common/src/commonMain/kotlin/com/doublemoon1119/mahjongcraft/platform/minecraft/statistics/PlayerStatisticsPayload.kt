package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import kotlinx.serialization.Serializable

/**
 * 對局數據的 S2C 回覆與同一位玩家的徽章。
 *
 * @property response 對局數據的回覆。
 * @property badges 徽章。查詢失敗，或加上徽章後超過回覆的大小上限時為 null。
 */
@Serializable
data class PlayerStatisticsPayload(
    val response: PlayerStatisticsResponseDto,
    val badges: StatisticsBadgesPayload?,
)
