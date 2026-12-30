package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一位玩家在一次權威交易中列入一個統計項目的內容。
 *
 * @property playerId 玩家 UUID。
 * @property itemId 項目 ID。
 * @property roundSerial 本場對局開始的第幾局，從 0 起算。
 * @property amount 和牌的數值。比例類的項目固定為 1。
 */
@MahjongCraftPlatformApi
data class StatisticsContribution(
    val playerId: Uuid,
    val itemId: String,
    val roundSerial: Int,
    val amount: Int = 1,
) {
    init {
        require(roundSerial >= 0) { "Round serial must not be negative" }
    }
}
