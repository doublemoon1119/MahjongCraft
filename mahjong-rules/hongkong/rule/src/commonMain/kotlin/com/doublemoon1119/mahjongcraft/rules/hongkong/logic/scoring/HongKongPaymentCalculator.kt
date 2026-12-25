package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import kotlin.uuid.Uuid

/** 香港麻將的付分計算，不修改玩家分數。 */
object HongKongPaymentCalculator {
    /**
     * 計算食出銃的付分，由出銃者一人支付。
     *
     * @param totalFan 套用上限後的番數。
     * @param discarderId 出銃者。
     * @return 付分結果。
     */
    fun forDiscard(totalFan: Int, discarderId: Uuid): WinSettlementResult = singlePayer(discarderId, HongKongPoints.forDiscard(totalFan))

    /**
     * 計算搶槓的付分，由開槓者一人支付自摸時三家合計的分數。原本的包牌不再成立。
     *
     * @param totalFan 套用上限後的番數。
     * @param declarerId 開槓者。
     * @return 付分結果。
     */
    fun forRobbedKong(totalFan: Int, declarerId: Uuid): WinSettlementResult = singlePayer(declarerId, HongKongPoints.forSelfDraw(totalFan) * OPPONENT_COUNT)

    /**
     * 計算自摸或花糊的付分。沒有人包牌時三位對手各付一份，有人包牌時由包牌者支付三家合計的分數。
     *
     * @param totalFan 套用上限後的番數。
     * @param opponentIds 食糊者以外的三位玩家。
     * @param liablePlayerId 包牌者。沒有時為 null。
     * @return 付分結果。
     */
    fun forSelfDraw(totalFan: Int, opponentIds: List<Uuid>, liablePlayerId: Uuid?): WinSettlementResult {
        require(opponentIds.distinct().size == OPPONENT_COUNT) { "A self-draw needs three different opponents" }
        require(liablePlayerId == null || liablePlayerId in opponentIds) { "The liable player must be an opponent" }
        val points = HongKongPoints.forSelfDraw(totalFan)
        return if (liablePlayerId == null) {
            WinSettlementResult(totalGained = points * OPPONENT_COUNT, paymentsByPlayerId = opponentIds.associateWith { points })
        } else {
            singlePayer(liablePlayerId, points * OPPONENT_COUNT).copy(paymentReasonIdsByPlayerId = mapOf(liablePlayerId to BuiltInPaymentReasonIds.PAO))
        }
    }

    /**
     * 建立由一人支付全部分數的結果。
     *
     * @param payerId 付款者。
     * @param points 支付的分數。
     * @return 付分結果。
     */
    private fun singlePayer(payerId: Uuid, points: Int): WinSettlementResult = WinSettlementResult(totalGained = points, paymentsByPlayerId = mapOf(payerId to points))

    /** 對手人數。 */
    private const val OPPONENT_COUNT: Int = 3
}
