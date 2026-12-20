package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import kotlin.uuid.Uuid

/** 計算四川麻將和牌的付款，不修改玩家分數。 */
object SichuanPaymentCalculator {
    /**
     * 每位付款者付出底分乘以 2 的番數次方；自摸且設定為加底時再多付一份底分。
     *
     * 分數超出整數範圍時拒絕計算，對局以規則錯誤中止，不付出繞回的分數。
     *
     * @param config 計分設定。
     * @param payerIds 付款者：別人打出的牌為打出者，自摸為其他仍在牌局中的玩家。
     * @param totalFan 封頂後的番數。
     * @param isTsumo 是否自摸。
     * @return 和牌者的總收入與每位付款者的金額。
     */
    fun calculate(
        config: SichuanScoreConfig,
        payerIds: List<Uuid>,
        totalFan: Int,
        isTsumo: Boolean,
    ): WinSettlementResult {
        require(totalFan in 0 until Int.SIZE_BITS - 1) { "Fan must be within the supported range" }
        val selfDrawBonus = if (isTsumo && config.selfDrawBonus == SichuanSelfDrawBonus.ADD_BASE) config.baseScore.toLong() else 0L
        val perPayer = config.baseScore.toLong() * (1L shl totalFan) + selfDrawBonus
        require(perPayer * payerIds.size <= Int.MAX_VALUE) { "Sichuan payment exceeds the supported point range" }
        val payments = payerIds.associateWith { perPayer.toInt() }
        return WinSettlementResult(totalGained = payments.values.sum(), paymentsByPlayerId = payments)
    }
}
