package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 玩家清單中的一位玩家。
 *
 * @property playerId 玩家 UUID。
 * @property name 玩家名稱。
 * @property isOnline 是否在線上。
 * @property access 可以查看的理由。沒有公開而不能查看時為 null。
 * @property hasMatches 是否有對局數據。不能查看時一律為 false。
 */
@Serializable
@SerialName("statistics_player_row")
data class StatisticsPlayerRowDto(
    val playerId: String,
    val name: String,
    val isOnline: Boolean,
    val access: StatisticsAccessDto?,
    val hasMatches: Boolean,
)
