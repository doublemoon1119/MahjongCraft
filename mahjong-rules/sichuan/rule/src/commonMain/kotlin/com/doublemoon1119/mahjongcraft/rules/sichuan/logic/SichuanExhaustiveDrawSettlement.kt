package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import kotlin.uuid.Uuid

/**
 * 牌牆摸完時的結算。要付錢的是還在牌局中的玩家：
 *
 * - 查花豬：手上還有定缺花色的牌的玩家是花豬，付給每位不是花豬的玩家封頂的分數，包含已經和牌離開的玩家。
 * - 查大叫：不是花豬也沒有聽牌的玩家，付給每位聽牌的玩家該玩家聽的牌中最大的番數。手上或副露還有定缺花色的牌時不算聽牌，
 *   關閉查花豬時也一樣。
 * - 退槓錢：花豬與沒聽牌的玩家把這局收到的槓錢退還付款者。已經呼叫轉移給別人的槓錢不退。
 *
 * 已經和牌離開的玩家不用付錢，查大叫也不付給他們。每項都可以在規則設定中關閉。花豬標上花豬的狀態；每項實際收付的雙方都列出那一項與
 * 自己因它增減的分數，依上面的順序排列。
 *
 * @property config 規則設定。
 */
internal class SichuanExhaustiveDrawSettlement(private val config: SichuanRuleConfig) {
    private val validator = SichuanLegalActionValidator(config)

    /**
     * 計算流局結算。
     *
     * @param tableState 牌牆已經摸完的桌況。
     * @return 流局結算。
     */
    fun settle(tableState: TableState): ExhaustiveDrawSettlementResult {
        val active = tableState.activePlayers
        val flowerPigIds = if (config.voidSuit && config.flowerPigCheck) active.filter(::isFlowerPig).map { it.id }.toSet() else emptySet()
        val waitsByPlayerId = active.filter { it.id !in flowerPigIds }.associate { it.id to waits(it) }.filterValues { it.isNotEmpty() }
        val bestFanByPlayerId = waitsByPlayerId.mapValues { (playerId, waits) ->
            val player = active.first { it.id == playerId }
            waits.maxOf { SichuanWinEvaluation(config).evaluateWait(tableState, player, IdentifiedTile(id = Uuid.NIL, tile = it)) }
        }
        val notReadyIds = active.map { it.id }.filter { it !in flowerPigIds && it !in bestFanByPlayerId }.toSet()
        val deltas = tableState.players.associate { it.id to 0L }.toMutableMap()
        val reasons = mutableMapOf<Uuid, LinkedHashMap<String, Long>>()

        fun pay(payerId: Uuid, receiverId: Uuid, amount: Long, reasonId: String) {
            deltas[payerId] = deltas.getValue(payerId) - amount
            deltas[receiverId] = deltas.getValue(receiverId) + amount
            listOf(payerId to -amount, receiverId to amount).forEach { (playerId, change) ->
                val playerReasons = reasons.getOrPut(playerId) { LinkedHashMap() }
                playerReasons[reasonId] = playerReasons.getOrElse(reasonId) { 0L } + change
            }
        }

        val score = config.scoreConfig
        flowerPigIds.forEach { pigId ->
            tableState.players.filter { it.id !in flowerPigIds }.forEach { pay(pigId, it.id, score.baseScore.toLong() shl score.fanCap, SichuanSettlementIds.FLOWER_PIG_CHECK) }
        }
        if (config.notReadyCheck) {
            notReadyIds.forEach { payerId ->
                bestFanByPlayerId.forEach { (readyId, fan) -> pay(payerId, readyId, score.baseScore.toLong() shl fan, SichuanSettlementIds.NOT_READY_CHECK) }
            }
        }
        if (config.kanRefundWhenNotReady) {
            val refunding = flowerPigIds + notReadyIds
            tableState.components[SichuanTableComponents.KAN_PAYMENTS]?.payments.orEmpty()
                .filter { it.receiverId in refunding && !(config.kanTransfer && SichuanKanTransfer.wasTransferred(tableState, it)) }
                .forEach { payment -> payment.paymentsByPlayerId.forEach { (payerId, amount) -> pay(payment.receiverId, payerId, amount.toLong(), SichuanSettlementIds.KAN_REFUND) } }
        }
        require(deltas.values.all { it in Int.MIN_VALUE..Int.MAX_VALUE }) { "Sichuan exhaustive draw payments exceed the supported point range" }
        return ExhaustiveDrawSettlementResult(
            reason = SichuanExhaustiveDrawReason.Normal,
            tenpaiPlayerIds = bestFanByPlayerId.keys,
            revealedHands = waitsByPlayerId.map { (playerId, waits) -> RevealedHandSettlement(playerId = playerId, waitingTiles = waits) },
            stickPotCollectorPlayerIds = emptySet(),
            scoreDeltas = deltas.mapValues { it.value.toInt() },
            statusIdsByPlayerId = flowerPigIds.associateWith { SichuanSettlementIds.FLOWER_PIG },
            paymentReasonsByPlayerId = reasons.mapValues { (_, playerReasons) ->
                playerReasons.map { (reasonId, amount) -> SettlementPaymentReason(reasonId, amount.toInt()) }
            },
        )
    }

    /**
     * 玩家目前等待的牌。啟用定缺時，手上或副露還有定缺花色的牌就沒有等待牌。
     *
     * @param player 玩家。
     * @return 等待的牌。
     */
    private fun waits(player: MahjongPlayer): Set<Tile> {
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT]
        if (config.voidSuit && voidSuit != null && player.hand.allTiles.any { (it.tile as? Tile.Numeric)?.suit == voidSuit }) return emptySet()
        return validator.waits(player.hand)
    }

    /**
     * 手上還有定缺花色的牌。
     *
     * @param player 玩家。
     * @return 是花豬時為 true。
     */
    private fun isFlowerPig(player: MahjongPlayer): Boolean {
        val voidSuit = player.components[SichuanPlayerComponents.VOID_SUIT] ?: return false
        return player.hand.standingTiles.any { (it.tile as? Tile.Numeric)?.suit == voidSuit }
    }
}
