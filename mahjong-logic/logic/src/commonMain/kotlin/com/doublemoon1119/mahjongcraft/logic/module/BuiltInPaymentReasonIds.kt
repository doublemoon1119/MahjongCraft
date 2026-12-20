package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/**
 * MahjongCraft 內建收付原因的穩定識別碼，例如 [WinSettlementResult.paymentReasonIdsByPlayerId] 與結算逐筆列出的收付。
 *
 * 不屬於任何單一規則：概念相同的規則共用同一個 ID，呈現層也只需登記一次顯示設定。規則想用自己的叫法時，見
 * [SettlementPaymentReasonIds]。
 */
object BuiltInPaymentReasonIds {
    /** 包牌：玩家因責任歸屬而替其他人承擔付款。 */
    val PAO: String = MahjongCraftMetadata.id("pao")

    /** 和牌：和牌者收取、付款者支付的和牌點數。 */
    val WIN: String = MahjongCraftMetadata.id("win_payment")

    /** 放槍：打出被別人榮和的牌的玩家付出的和牌點數。 */
    val DEAL_IN: String = MahjongCraftMetadata.id("deal_in_payment")

    /** 被自摸：別人自摸時其他玩家付出的和牌點數。 */
    val SELF_DRAWN_ON: String = MahjongCraftMetadata.id("self_drawn_on_payment")

    /** 場上累積的點數，由規則分給收款者，例如日麻的供託。 */
    val STICK_POT: String = MahjongCraftMetadata.id("stick_pot_payment")

    /** 連莊點數，例如日麻的本場。 */
    val COMBO_BONUS: String = MahjongCraftMetadata.id("combo_bonus_payment")
}
