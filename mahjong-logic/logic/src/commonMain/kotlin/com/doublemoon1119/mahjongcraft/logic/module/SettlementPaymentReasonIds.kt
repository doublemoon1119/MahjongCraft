package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 結算逐筆列出收付時，平台算出的各項收付使用的原因 ID。
 *
 * 預設是 [BuiltInPaymentReasonIds] 的通用 ID。規則可以換成自己的 ID，讓呈現層顯示規則自己的叫法，例如日麻把連莊點數
 * 叫「本場」。
 *
 * @property win 和牌者收到的和牌點數。
 * @property dealIn 打出被別人榮和的牌的玩家付出的和牌點數，例如日麻的放銃。
 * @property selfDrawnOn 別人自摸時其他玩家付出的和牌點數。
 * @property stickPot 場上累積點數的分配。
 * @property comboBonus 連莊點數。
 */
data class SettlementPaymentReasonIds(
    val win: String = BuiltInPaymentReasonIds.WIN,
    val dealIn: String = BuiltInPaymentReasonIds.DEAL_IN,
    val selfDrawnOn: String = BuiltInPaymentReasonIds.SELF_DRAWN_ON,
    val stickPot: String = BuiltInPaymentReasonIds.STICK_POT,
    val comboBonus: String = BuiltInPaymentReasonIds.COMBO_BONUS,
) {
    /** 和牌點數本身的收付原因：收到的和牌點數、放槍與被自摸。只有其中一筆的玩家，那一筆就是分數變化本身。 */
    val winPayments: Set<String> get() = setOf(win, dealIn, selfDrawnOn)

    init {
        listOf(win, dealIn, selfDrawnOn, stickPot, comboBonus).forEach { reasonId ->
            NamespacedId.requireValid(reasonId) { "Settlement payment reason ID must be namespaced: $reasonId" }
        }
    }

    /**
     * 沒有規則指定原因的和牌點數收付該列在哪個原因下。
     *
     * @param amount 收付金額，正數為收入。
     * @param isTsumo 是否為自摸。
     * @return 收入為 [win]；支出在自摸時為 [selfDrawnOn]，榮和時為 [dealIn]。
     */
    fun winPayment(amount: Int, isTsumo: Boolean): String = when {
        amount >= 0 -> win
        isTsumo -> selfDrawnOn
        else -> dealIn
    }
}
