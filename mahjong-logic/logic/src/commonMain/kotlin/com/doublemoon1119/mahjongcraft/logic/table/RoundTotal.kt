package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 本局有多筆結算時，本局結束時一併列出的整局合計：從本局第一筆列出的結算之前到本局結束，每位玩家的分數變化與收付。
 *
 * @property players 每位玩家的合計，依座位順序排列。
 */
data class RoundTotal(val players: List<RoundTotalPlayer>) {
    init {
        require(players.isNotEmpty()) { "Round total must list the players" }
        require(players.map { it.playerId }.distinct().size == players.size) { "Round total players must not repeat" }
    }
}
