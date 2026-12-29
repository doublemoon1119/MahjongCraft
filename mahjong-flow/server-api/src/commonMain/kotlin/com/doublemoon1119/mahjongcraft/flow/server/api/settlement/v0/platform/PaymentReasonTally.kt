package com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/** 依玩家與原因累計結算收付，保留每位玩家各原因第一次出現的順序。 */
@MahjongCraftPlatformApi
class PaymentReasonTally {
    private val amounts = linkedMapOf<Uuid, LinkedHashMap<String, Long>>()

    /**
     * 累加 [playerId] 因 [reasonId] 的收付。
     *
     * @param playerId 玩家。
     * @param reasonId 收付原因。
     * @param amount 收入為正、付出為負的金額。
     */
    fun add(playerId: Uuid, reasonId: String, amount: Long) {
        val byReason = amounts.getOrPut(playerId) { linkedMapOf() }
        byReason[reasonId] = (byReason[reasonId] ?: 0L) + amount
    }

    /** 每位玩家所有原因的合計。 */
    fun totals(): Map<Uuid, Long> = amounts.mapValues { (_, byReason) -> byReason.values.sum() }

    /** 所有玩家各原因的累計金額。 */
    fun amounts(): List<Long> = amounts.values.flatMap { it.values }

    /**
     * 每位玩家金額不為 0 的原因，依第一次出現的順序。沒有任何收付的玩家不出現。
     *
     * @return 收付原因。呼叫端必須先確認金額都在 [Int] 範圍內。
     */
    fun reasons(): Map<Uuid, List<SettlementPaymentReason>> = amounts.mapValues { (_, byReason) ->
        byReason.filterValues { it != 0L }.map { (reasonId, amount) -> SettlementPaymentReason(reasonId, amount.toInt()) }
    }.filterValues { it.isNotEmpty() }
}
