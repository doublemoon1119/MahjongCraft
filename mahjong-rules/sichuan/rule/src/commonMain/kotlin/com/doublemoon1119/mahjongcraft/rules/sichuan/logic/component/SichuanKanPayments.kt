package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

/**
 * 這一局依序收付的槓錢。
 *
 * @property payments 依收付順序排列的槓錢。
 */
data class SichuanKanPayments(val payments: List<SichuanKanPayment>) {
    /**
     * 加上一筆槓錢。
     *
     * @param payment 新的槓錢。
     * @return 加上後的紀錄。
     */
    operator fun plus(payment: SichuanKanPayment): SichuanKanPayments = SichuanKanPayments(payments + payment)
}
