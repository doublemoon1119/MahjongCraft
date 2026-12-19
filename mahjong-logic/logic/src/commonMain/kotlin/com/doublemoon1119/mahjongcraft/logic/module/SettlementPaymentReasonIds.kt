package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 結算逐筆列出收付時，平台算出的各項收付使用的原因 ID。
 *
 * 預設是 [BuiltInPaymentReasonIds] 的通用 ID。規則可以換成自己的 ID，讓呈現層顯示規則自己的叫法，例如日麻把連莊點數
 * 叫「本場」。
 *
 * @property win 和牌點數。
 * @property stickPot 場上累積點數的分配。
 * @property comboBonus 連莊點數。
 */
data class SettlementPaymentReasonIds(
    val win: String = BuiltInPaymentReasonIds.WIN,
    val stickPot: String = BuiltInPaymentReasonIds.STICK_POT,
    val comboBonus: String = BuiltInPaymentReasonIds.COMBO_BONUS,
) {
    init {
        listOf(win, stickPot, comboBonus).forEach { reasonId ->
            NamespacedId.requireValid(reasonId) { "Settlement payment reason ID must be namespaced: $reasonId" }
        }
    }
}
