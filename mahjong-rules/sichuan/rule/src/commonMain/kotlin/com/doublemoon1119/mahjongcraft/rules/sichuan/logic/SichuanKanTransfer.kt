package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import kotlin.uuid.Uuid

/**
 * 呼叫轉移：槓牌後補摸、打出的牌被人和下時，槓牌者把槓錢轉給和牌者。
 *
 * 補摸後又接著槓時，從第一個槓到這次打牌之間的每個槓都算在內，收到的槓錢全部一起轉出。
 *
 * 一炮多響時，槓錢交給從點炮者的下家起算的第一位和牌者。
 */
internal object SichuanKanTransfer {
    /**
     * 找出點炮者這次要轉出的槓錢。
     *
     * @param tableState 和牌結算前的桌況。
     * @param discarderId 點炮者。
     * @return 要轉出的每筆槓錢。點炮者剛才不是槓後打牌（例如加槓被搶），或這些槓都沒有收到槓錢時為空清單。
     */
    fun transferredPayments(tableState: TableState, discarderId: Uuid): List<SichuanKanPayment> {
        val history = tableState.players.firstOrNull { it.id == discarderId }?.actionHistory.orEmpty()
        val kanTileIds = kansBeforeLastDiscard(history).mapTo(mutableSetOf()) { it.tileId }
        return tableState.components[SichuanTableComponents.KAN_PAYMENTS]
            ?.payments
            .orEmpty()
            .filter { it.receiverId == discarderId && it.kanTileId in kanTileIds }
    }

    /**
     * 判斷一筆槓錢是否已經因呼叫轉移交給別人：這次槓之後只有補摸與接著的槓，最後打出的那張牌被人和下。
     *
     * @param tableState 目前桌況。
     * @param payment 要判斷的槓錢。
     * @return 已經轉出時為 true。
     */
    fun wasTransferred(tableState: TableState, payment: SichuanKanPayment): Boolean {
        val history = tableState.players.firstOrNull { it.id == payment.receiverId }?.actionHistory ?: return false
        val kanIndex = history.indexOfLast { it is GameAction.Kan && it.tileId == payment.kanTileId }
        if (kanIndex < 0) return false
        val discardIndex = (kanIndex until history.size).firstOrNull { history[it] is GameAction.Discard } ?: return false
        val kans = kansBeforeLastDiscard(history.subList(0, discardIndex + 1))
        if (kans.none { it.tileId == payment.kanTileId }) return false
        val discard = history[discardIndex] as GameAction.Discard
        return tableState.players.any { player -> player.actionHistory.any { it is GameAction.Ron && it.tileId == discard.tileId } }
    }

    /**
     * 找出最後一筆打牌之前連續的槓，每個槓之後都緊接補摸。
     *
     * @param actions 動作紀錄。
     * @return 連續的槓，由近到遠。最後一筆不是打牌，或打牌前不是槓後補摸時為空清單。
     */
    private fun kansBeforeLastDiscard(actions: List<GameAction>): List<GameAction.Kan> {
        if (actions.lastOrNull() !is GameAction.Discard) return emptyList()
        return actions.dropLast(1)
            .asReversed()
            .chunked(KAN_DRAW_LENGTH)
            .map { step -> (step.getOrNull(1) as? GameAction.Kan)?.takeIf { step[0] == GameAction.Draw } }
            .takeWhile { it != null }
            .filterNotNull()
    }

    /** 槓與補摸兩個動作。 */
    private const val KAN_DRAW_LENGTH = 2
}
