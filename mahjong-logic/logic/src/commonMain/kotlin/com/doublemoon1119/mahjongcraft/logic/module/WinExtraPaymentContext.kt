package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 一次和牌的全部和牌者一起決定額外收付時的情境。
 *
 * @property tableState 套用本次和牌結算前的桌況。
 * @property winnerIds 這次的和牌者，從點炮者的下家起依座位順序排列。自摸只有和牌者一人。不會是空清單。
 * @property discarderId 點炮者，搶槓時為加槓的玩家。自摸為 null。
 * @property resolutions 各和牌者的手牌結算。與和牌等價但沒有手牌結算的結果為空 map。
 */
data class WinExtraPaymentContext(
    val tableState: TableState,
    val winnerIds: List<Uuid>,
    val discarderId: Uuid?,
    val resolutions: Map<Uuid, WinResolutionResult>,
) {
    init {
        require(winnerIds.isNotEmpty()) { "A win needs at least one winner" }
        require(winnerIds.distinct().size == winnerIds.size) { "Winners must be distinct" }
    }
}
