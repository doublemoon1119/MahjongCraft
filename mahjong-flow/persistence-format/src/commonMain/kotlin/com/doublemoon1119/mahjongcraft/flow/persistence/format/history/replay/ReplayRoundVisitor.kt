package com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay

import kotlinx.serialization.json.JsonElement

/** 依序接收精簡 Replay 每一局內容的接收者，見 [CompactReplayCodec.visitRounds]。 */
interface ReplayRoundVisitor {
    /**
     * 一局開始。之後收到的交易都屬於這一局，直到下一次呼叫。
     *
     * @param number 局在場次中的序號，從 1 起算。
     * @param openingTileTypes 開局時各張牌的牌種索引，依局內牌索引排列。
     * @param initial 開局時、套用第一筆交易之前的遊戲內容投影。
     */
    fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement)

    /**
     * 這一局的下一筆交易。
     *
     * @param transaction 交易內容。
     */
    fun transaction(transaction: DecodedReplayTransaction)
}
