package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPaymentCalculator
import kotlin.uuid.Uuid

/**
 * 已成立的花糊與付分。
 *
 * @property winnerId 食糊的玩家。
 * @property handValue 計番結果。
 * @property settlement 付分結果。
 */
data class HongKongFlowerWin(
    val winnerId: Uuid,
    val handValue: HongKongHandValueResult,
    val settlement: WinSettlementResult,
) {
    /** 花糊的計算。 */
    companion object {
        /**
         * 計算剛亮出最後一張花牌時的花糊。照自摸付分，有人包牌時由包牌者支付。
         *
         * @param tableState 花牌已亮出、尚未補牌的桌況。
         * @param winnerId 食糊的玩家。
         * @param isOpening 是否為開局補花。
         * @return 花糊與付分。
         * @throws IllegalStateException 花牌不足時拋出。
         */
        fun resolve(tableState: TableState, winnerId: Uuid, isOpening: Boolean): HongKongFlowerWin {
            val config = tableState.config as HongKongRuleConfig
            val evaluation = HongKongWinEvaluation(config)
            val winner = tableState.players.first { it.id == winnerId }
            val handValue = evaluation.evaluateFlowerWin(tableState, winner, isOpening)
            check(handValue.isWinningHand) { "The revealed flowers do not form a win" }
            val settlement = HongKongPaymentCalculator(config.scoreConfig).forSelfDraw(
                totalFan = handValue.totalFan,
                opponentIds = tableState.players.map { it.id } - winnerId,
                liablePlayerId = HongKongLiabilityRules.liablePlayerId(tableState, winner, evaluation.consecutiveKongs(winner)),
            )
            return HongKongFlowerWin(winnerId, handValue, settlement)
        }
    }
}
