package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.jvm.JvmField

/**
 * 規則選擇視窗開啟的時間點，同時決定選完後牌局從哪裡接續。
 *
 * 這些是 Flow 可以暫停再接續的固定位置，不代表選擇的種類。同一個時間點可以有不同規則的各種選擇。
 * 每個時間點只有一個實例，只能使用這裡列出的。以後可能增加新的時間點，用 `when` 判斷時要有 `else`。
 *
 * @property name 固定的名稱，存檔與牌譜以它記錄時間點。
 */
class RuleDecisionTiming private constructor(val name: String) {
    override fun toString(): String = name

    /** 所有時間點。 */
    companion object {
        /** 發牌後、一般摸打前。選完後開始一般摸打。 */
        @JvmField
        val ROUND_START: RuleDecisionTiming = RuleDecisionTiming("ROUND_START")

        /** 上一個動作已套用、還不到下一位玩家摸牌，例如摸牌後的補花。選完後由規則完成這串後續處理。 */
        @JvmField
        val DRAW_FOLLOW_UP: RuleDecisionTiming = RuleDecisionTiming("DRAW_FOLLOW_UP")

        /**
         * 目前玩家從牌山摸牌之前。選完後由規則處理，本局沒有結束時照常摸牌。
         *
         * 選完後摸牌前會再詢問一次規則，所以規則要把選擇的結果寫進桌況，已經選過就不再開啟。
         */
        @JvmField
        val BEFORE_DRAW: RuleDecisionTiming = RuleDecisionTiming("BEFORE_DRAW")

        /** 牌山摸完、沒有其他特殊結果成立，一般流局結算前。選完後進行一般流局結算。 */
        @JvmField
        val BEFORE_EXHAUSTIVE_DRAW: RuleDecisionTiming = RuleDecisionTiming("BEFORE_EXHAUSTIVE_DRAW")

        /** 和牌後規則判定本局繼續時。選完後回到一般摸打。 */
        @JvmField
        val WIN_CONTINUES: RuleDecisionTiming = RuleDecisionTiming("WIN_CONTINUES")

        /** 本局結算完成、開下一局或判定終局前。選完後才開下一局或判定終局。本局已結算，選擇的結果不能改變分數。 */
        @JvmField
        val ROUND_END: RuleDecisionTiming = RuleDecisionTiming("ROUND_END")

        /** 所有時間點，依一局中出現的順序排列。 */
        val entries: List<RuleDecisionTiming> = listOf(ROUND_START, DRAW_FOLLOW_UP, BEFORE_DRAW, BEFORE_EXHAUSTIVE_DRAW, WIN_CONTINUES, ROUND_END)

        /**
         * 依名稱查詢時間點。
         *
         * @param name 時間點的 [RuleDecisionTiming.name]。
         * @return 對應的時間點；沒有這個名稱時為 null。
         */
        fun find(name: String): RuleDecisionTiming? = entries.find { it.name == name }
    }
}
