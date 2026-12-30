package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一個玩家統計項目的累計。
 *
 * @property itemId 項目 ID。
 * @property isShare 是否為比例。否則為平均值。
 * @property total 符合的次數，或數值合計。
 * @property base 全部次數。沒有可以計算的局或和牌時為 0。
 */
@Serializable
@SerialName("player_statistics_item")
data class PlayerStatisticsItemDto(
    val itemId: String,
    val isShare: Boolean,
    val total: Long,
    val base: Long,
)
