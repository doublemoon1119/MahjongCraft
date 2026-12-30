package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一次和牌結算中與對局數據有關的內容。和牌後本局繼續的規則，同一局可以有多筆。
 *
 * @property roundSerial 本場對局開始的第幾局，從 0 起算。連莊與重來的局也各算一局。
 * @property winnerIds 和牌的玩家。
 * @property selfDrawnWinnerIds 其中宣告自摸和牌的玩家。由規則直接成立的和牌（例如台灣麻將的八仙過海）不列入。
 * @property discarderIds 放銃的玩家，包括被搶槓的玩家。只因包牌等理由付款的玩家不列入。
 */
@MahjongCraftPlatformApi
data class RoundWinRecord(
    val roundSerial: Int,
    val winnerIds: Set<Uuid>,
    val selfDrawnWinnerIds: Set<Uuid>,
    val discarderIds: Set<Uuid>,
) {
    init {
        require(roundSerial >= 0) { "Round serial must not be negative" }
        require(winnerIds.isNotEmpty()) { "A win record must have a winner" }
        require(winnerIds.containsAll(selfDrawnWinnerIds)) { "Self-drawn winners must be winners" }
    }
}
