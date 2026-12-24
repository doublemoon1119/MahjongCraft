package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoScoreConfig
import kotlin.uuid.Uuid

/** 國標麻將的付款計算。 */
object GuobiaoPaymentCalculator {
    /**
     * 計算和牌付款。
     *
     * - 自摸：三位對手各付底分加番數。
     * - 和別人的牌：打出這張牌的玩家付底分加番數，另外兩位只付底分。
     *
     * @param opponentIds 和牌者的三位對手。
     * @param totalFan 包含花牌的總番數。
     * @param discarderId 打出或加槓和牌張的玩家。自摸時為 null。
     * @return 和牌者的總收入與每位對手的付款。
     */
    fun calculate(opponentIds: List<Uuid>, totalFan: Int, discarderId: Uuid?): WinSettlementResult {
        require(opponentIds.size == OPPONENT_COUNT && opponentIds.distinct().size == OPPONENT_COUNT) { "Guobiao settlement requires three opponents" }
        require(discarderId == null || discarderId in opponentIds) { "Discarder must be an opponent" }
        require(totalFan > 0) { "A win must have at least one fan" }
        val payments = opponentIds.associateWith { payer ->
            GuobiaoScoreConfig.BASE_SCORE + (if (discarderId == null || discarderId == payer) totalFan else 0)
        }
        return WinSettlementResult(totalGained = payments.values.sum(), paymentsByPlayerId = payments)
    }

    /**
     * 和別人的牌時和牌者的總收入。
     *
     * @param totalFan 包含花牌的總番數。
     * @return 三位對手付款的總和。
     */
    internal fun discardWinTotal(totalFan: Int): Int = GuobiaoScoreConfig.BASE_SCORE * OPPONENT_COUNT + totalFan

    /** 和牌者的對手人數。 */
    private const val OPPONENT_COUNT: Int = 3
}
