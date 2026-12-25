package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import kotlin.uuid.Uuid

/**
 * 香港麻將的付分計算，不修改玩家分數。
 *
 * @property config 計分設定。
 */
class HongKongPaymentCalculator(private val config: HongKongScoreConfig) {
    /** 依設定倍率的分數表。 */
    private val points = HongKongPoints(config.pointScale)

    /**
     * 計算食出銃的付分，依設定由出銃者一人支付，或由三位對手分攤。
     *
     * @param totalFan 套用上限後的番數。
     * @param opponentIds 食糊者以外的三位玩家。
     * @param discarderId 出銃者。
     * @return 付分結果。
     */
    fun forDiscard(totalFan: Int, opponentIds: List<Uuid>, discarderId: Uuid): WinSettlementResult {
        requireOpponents(opponentIds)
        require(discarderId in opponentIds) { "The discarder must be an opponent" }
        val total = points.forDiscard(totalFan)
        val discarderPoints = discarderPayment(totalFan)
        return when (config.discardPayment) {
            HongKongDiscardPayment.DiscarderOnly -> singlePayer(discarderId, discarderPoints)
            HongKongDiscardPayment.Shared -> {
                val otherPoints = (total - discarderPoints) / (OPPONENT_COUNT - 1)
                WinSettlementResult(totalGained = total, paymentsByPlayerId = opponentIds.associateWith { if (it == discarderId) discarderPoints else otherPoints })
            }
        }
    }

    /**
     * 計算食出銃時出銃者自己支付的分數。
     *
     * @param totalFan 套用上限後的番數。
     * @return 出銃者支付的分數。
     */
    fun discarderPayment(totalFan: Int): Int = when (config.discardPayment) {
        HongKongDiscardPayment.DiscarderOnly -> points.forDiscard(totalFan)
        HongKongDiscardPayment.Shared -> points.forDiscard(totalFan) / 2
    }

    /**
     * 計算搶槓的付分，由開槓者一人支付自摸時三家合計的分數。原本的包牌不再成立。
     *
     * @param totalFan 套用上限後的番數。
     * @param declarerId 開槓者。
     * @return 付分結果。
     */
    fun forRobbedKong(totalFan: Int, declarerId: Uuid): WinSettlementResult = singlePayer(declarerId, points.forSelfDraw(totalFan) * OPPONENT_COUNT)

    /**
     * 計算自摸或花糊的付分。沒有人包牌時三位對手各付一份，有人包牌時由包牌者支付三家合計的分數。
     *
     * @param totalFan 套用上限後的番數。
     * @param opponentIds 食糊者以外的三位玩家。
     * @param liablePlayerId 包牌者。沒有時為 null。
     * @return 付分結果。
     */
    fun forSelfDraw(totalFan: Int, opponentIds: List<Uuid>, liablePlayerId: Uuid?): WinSettlementResult {
        requireOpponents(opponentIds)
        require(liablePlayerId == null || liablePlayerId in opponentIds) { "The liable player must be an opponent" }
        val share = points.forSelfDraw(totalFan)
        return if (liablePlayerId == null) {
            WinSettlementResult(totalGained = share * OPPONENT_COUNT, paymentsByPlayerId = opponentIds.associateWith { share })
        } else {
            singlePayer(liablePlayerId, share * OPPONENT_COUNT).copy(paymentReasonIdsByPlayerId = mapOf(liablePlayerId to BuiltInPaymentReasonIds.PAO))
        }
    }

    /**
     * 確認對手是三位不同的玩家。
     *
     * @param opponentIds 食糊者以外的玩家。
     */
    private fun requireOpponents(opponentIds: List<Uuid>) {
        require(opponentIds.distinct().size == OPPONENT_COUNT) { "A win needs three different opponents" }
    }

    /**
     * 建立由一人支付全部分數的結果。
     *
     * @param payerId 付款者。
     * @param amount 支付的分數。
     * @return 付分結果。
     */
    private fun singlePayer(payerId: Uuid, amount: Int): WinSettlementResult = WinSettlementResult(totalGained = amount, paymentsByPlayerId = mapOf(payerId to amount))

    /** 付分計算使用的固定值。 */
    private companion object {
        /** 對手人數。 */
        const val OPPONENT_COUNT: Int = 3
    }
}
