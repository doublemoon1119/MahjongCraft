package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 國標麻將每圈結束後的換位。
 *
 * - 第二圈與第四圈開始時，東家與南家互換，西家與北家互換。
 * - 第三圈開始時，北、西、東、南家依序改坐東、南、西、北。北家因此接連在兩圈坐莊。
 */
object GuobiaoSeatRotation {
    /** 一圈的局數。 */
    const val ROUNDS_PER_WIND: Int = 4

    /** 進入第二圈與第四圈時，新的東、南、西、北家原本的座位。 */
    private val SWAP_NEIGHBOURS: List<Int> = listOf(1, 0, 3, 2)

    /** 進入第三圈時，新的東、南、西、北家原本的座位。 */
    private val MIDDLE_ROTATION: List<Int> = listOf(3, 2, 0, 1)

    /**
     * 取得一圈結束後的新座位順序。
     *
     * @param tableState 剛結束的一局。
     * @return 下一局的座位順序。還沒打完一圈時為 null。
     */
    fun nextSeatOrder(tableState: TableState): List<Uuid>? {
        val nextIndex = tableState.roundPosition.sequenceIndex + 1
        if (nextIndex % ROUNDS_PER_WIND != 0) return null
        // 每圈最後一局由北家坐莊，下一位就是這一圈的東家。
        val eastIndex = (tableState.dealerIndex + 1) % ROUNDS_PER_WIND
        val winds = List(ROUNDS_PER_WIND) { tableState.players[(eastIndex + it) % ROUNDS_PER_WIND].id }
        val sources = if (nextIndex / ROUNDS_PER_WIND % 2 == 0) MIDDLE_ROTATION else SWAP_NEIGHBOURS
        val order = MutableList(ROUNDS_PER_WIND) { tableState.players[it].id }
        sources.forEachIndexed { wind, source -> order[(eastIndex + wind) % ROUNDS_PER_WIND] = winds[source] }
        return order
    }

    /**
     * 取得下一局的莊家：同一圈內交給下一位，換圈時由新的東家坐莊。
     *
     * @param tableState 剛結束的一局。
     * @return 下一任莊家。
     */
    fun nextDealer(tableState: TableState): RoundTransitionDirective {
        val order = nextSeatOrder(tableState) ?: return RoundTransitionDirective.PassToNextSeat
        val nextEast = order[(tableState.dealerIndex + 1) % ROUNDS_PER_WIND]
        return if (nextEast == tableState.dealerPlayerId) RoundTransitionDirective.RepeatDealer else RoundTransitionDirective.PassTo(nextEast)
    }
}
