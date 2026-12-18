package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import kotlin.uuid.Uuid

/**
 * 呼叫轉移：槓牌後補摸、打出的牌被人和下時，槓牌者把這次槓收到的槓錢轉給和牌者。
 *
 * 一炮多響時，槓錢交給從點炮者的下家起算的第一位和牌者。
 */
internal object SichuanKanTransfer {
    /**
     * 找出點炮者這次要轉出的槓錢。
     *
     * @param tableState 和牌結算前的桌況。
     * @param discarderId 點炮者。
     * @return 要轉出的槓錢。點炮者剛才不是槓後打牌，或這次槓沒有收到槓錢時為 null。
     */
    fun transferredPayment(tableState: TableState, discarderId: Uuid): SichuanKanPayment? {
        val discarder = tableState.players.firstOrNull { it.id == discarderId } ?: return null
        val kan = discardAfterKan(discarder.actionHistory)?.first ?: return null
        return tableState.components[SichuanTableComponents.KAN_PAYMENTS]
            ?.payments
            ?.lastOrNull { it.receiverId == discarderId && it.kanTileId == kan.tileId }
    }

    /**
     * 判斷一筆槓錢是否已經因呼叫轉移交給別人：槓牌者槓後補摸打出的那張牌被人和下。
     *
     * @param tableState 目前桌況。
     * @param payment 要判斷的槓錢。
     * @return 已經轉出時為 true。
     */
    fun wasTransferred(tableState: TableState, payment: SichuanKanPayment): Boolean {
        val receiver = tableState.players.firstOrNull { it.id == payment.receiverId } ?: return false
        val history = receiver.actionHistory
        val kanIndex = history.indexOfLast { it is GameAction.Kan && it.tileId == payment.kanTileId }
        if (kanIndex < 0) return false
        val discard = discardAfterKan(history.subList(0, minOf(kanIndex + KAN_DRAW_DISCARD_LENGTH, history.size)))?.second ?: return false
        return tableState.players.any { player -> player.actionHistory.any { it is GameAction.Ron && it.tileId == discard.tileId } }
    }

    /**
     * 動作紀錄最後三筆是否為槓、補摸、打牌。
     *
     * @param actions 動作紀錄。
     * @return 槓與打牌動作。不是槓後打牌時為 null。
     */
    private fun discardAfterKan(actions: List<GameAction>): Pair<GameAction.Kan, GameAction.Discard>? {
        if (actions.size < KAN_DRAW_DISCARD_LENGTH) return null
        val (kan, draw, discard) = actions.takeLast(KAN_DRAW_DISCARD_LENGTH)
        if (kan !is GameAction.Kan || draw != GameAction.Draw || discard !is GameAction.Discard) return null
        return kan to discard
    }

    /** 槓、補摸、打牌三個動作。 */
    private const val KAN_DRAW_DISCARD_LENGTH = 3
}
