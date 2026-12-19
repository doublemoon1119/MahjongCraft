package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/**
 * 和牌時規則依全部和牌者決定的一項額外收付，見 [MahjongRuleModule.resolveWinExtraPayments]。
 *
 * @property reasonId 收付原因的完整 namespaced ID，意義由提供它的規則定義，例如四川麻將的呼叫轉移。
 * @property scoreDeltas 各玩家因這項收付的分數變化，只含有變化的玩家。
 */
data class WinExtraPayment(
    val reasonId: String,
    val scoreDeltas: Map<Uuid, Int>,
) {
    init {
        NamespacedId.requireValid(reasonId) { "Win extra payment reason ID must be namespaced: $reasonId" }
        require(scoreDeltas.values.none { it == 0 }) { "Win extra payments list only players whose score changes" }
    }
}
