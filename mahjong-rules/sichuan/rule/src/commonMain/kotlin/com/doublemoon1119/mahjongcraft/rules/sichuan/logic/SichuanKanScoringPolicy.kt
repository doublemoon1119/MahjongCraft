package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoring
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringContext
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringPolicy
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayments
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import kotlin.uuid.Uuid

/**
 * 四川麻將槓牌當下收的槓錢，並記在桌況供呼叫轉移與流局退槓錢使用。
 *
 * - 暗槓：其他仍在牌局中的玩家各付 2 份底分。
 * - 加槓：用剛摸到的牌加槓時，其他仍在牌局中的玩家各付 1 份底分；用早就在手上的牌加槓不收。
 * - 明槓：打出那張牌的玩家付 2 份底分。
 *
 * 暗槓的收付原因是下雨，明槓與加槓是刮風。
 *
 * @property config 計分設定。
 */
internal class SichuanKanScoringPolicy(private val config: SichuanScoreConfig) : ActionScoringPolicy {
    override fun resolve(context: ActionScoringContext): ActionScoring? {
        val kan = context.action as? GameAction.Kan ?: return null
        val before = context.tableStateBeforeAction
        val others = before.activePlayers.map { it.id }.filter { it != context.actorPlayerId }
        val payments: Map<Uuid, Int> = when (kan.type) {
            GameAction.KanType.CLOSED_KAN -> others.associateWith { CONCEALED_KAN_UNITS * config.baseScore }
            GameAction.KanType.ADDED_KAN -> {
                val drawn = before.players.first { it.id == context.actorPlayerId }.hand.lastDrawn
                if (drawn?.id == kan.tileId) others.associateWith { ADDED_KAN_UNITS * config.baseScore } else emptyMap()
            }
            GameAction.KanType.OPEN_KAN -> context.sourcePlayerId?.let { mapOf(it to OPEN_KAN_UNITS * config.baseScore) }.orEmpty()
        }
        if (payments.isEmpty()) return null
        val payment = SichuanKanPayment(receiverId = context.actorPlayerId, kanTileId = kan.tileId, paymentsByPlayerId = payments)
        val recorded = before.components[SichuanTableComponents.KAN_PAYMENTS] ?: SichuanKanPayments(emptyList())
        return ActionScoring(
            reasonId = if (kan.type == GameAction.KanType.CLOSED_KAN) SichuanSettlementIds.KAN_RAIN else SichuanSettlementIds.KAN_WIND,
            scoreDeltas = payments.mapValues { -it.value } + (context.actorPlayerId to payment.total),
            potDeposit = 0,
            tableComponents = ComponentPatch.basedOn(
                current = before.components,
                values = ComponentSet.EMPTY.with(SichuanTableComponents.KAN_PAYMENTS, recorded + payment),
            ),
        )
    }

    private companion object {
        /** 暗槓每位付款者付的底分份數。 */
        const val CONCEALED_KAN_UNITS = 2

        /** 加槓每位付款者付的底分份數。 */
        const val ADDED_KAN_UNITS = 1

        /** 明槓打出者付的底分份數。 */
        const val OPEN_KAN_UNITS = 2
    }
}
