package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 一位玩家在一次結算中，因同一個原因收付的分數，例如川麻流局時的查大叫。
 *
 * @property reasonId 原因的完整 namespaced ID，意義由提供它的規則定義。
 * @property amount 這位玩家因這個原因增減的分數，收入為正、付出為負。
 */
data class SettlementPaymentReason(
    val reasonId: String,
    val amount: Int,
) {
    init {
        NamespacedId.requireValid(reasonId) { "Settlement payment reason ID must be namespaced: $reasonId" }
    }

    /** 收付原因清單的檢查，供結算結果、本局結算摘要與牌譜共用。 */
    companion object {
        /**
         * 確認一位玩家的收付原因不重複，而且金額加總等於這位玩家的分數變化。
         *
         * @param reasons 依規則的結算順序排列的收付原因。
         * @param delta 這位玩家這次結算的分數變化。
         * @return 原因不為空、不重複，而且加總相符時為 true。
         */
        fun isConsistent(reasons: List<SettlementPaymentReason>, delta: Long): Boolean = reasons.isNotEmpty() &&
            reasons.map { it.reasonId }.distinct().size == reasons.size &&
            reasons.sumOf { it.amount.toLong() } == delta
    }
}
