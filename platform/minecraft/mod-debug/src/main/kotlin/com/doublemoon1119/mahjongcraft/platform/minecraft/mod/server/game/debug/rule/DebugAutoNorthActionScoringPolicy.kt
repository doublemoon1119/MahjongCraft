package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.rule

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoring
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringContext
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringPolicy
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPaymentReasonIds

/**
 * 拔北與槓牌成立當下的收付。
 *
 * - 拔北：拔北的玩家把一根立直棒的點數付進供託，之後和牌的玩家連同立直棒一起收走。
 * - 明槓：放槓的玩家付 [OPEN_KAN_PAYMENT] 給開槓的玩家。
 * - 暗槓與加槓：其他玩家各付 [CLOSED_KAN_PAYMENT_PER_PLAYER] 給開槓的玩家。
 *
 * 其他動作不收付。
 */
internal object DebugAutoNorthActionScoringPolicy : ActionScoringPolicy {
    override fun resolve(context: ActionScoringContext): ActionScoring? {
        val stateAfterAction = context.tableStateAfterAction
        return when {
            context.action == RIICHI_PULL_NORTH_GAME_ACTION -> {
                val potPoints = stateAfterAction.riichiPotPoints()
                require(potPoints <= Int.MAX_VALUE - RIICHI_STICK_POINTS) { "Riichi pot points overflow" }
                ActionScoring(
                    reasonId = RiichiPaymentReasonIds.RIICHI_STICK,
                    scoreDeltas = mapOf(context.actorPlayerId to -RIICHI_STICK_POINTS),
                    potDeposit = RIICHI_STICK_POINTS,
                    tableComponents = ComponentPatch.basedOn(stateAfterAction.components, values = ComponentSet.EMPTY.with(RiichiTableComponents.POT_POINTS, potPoints + RIICHI_STICK_POINTS)),
                )
            }
            context.action is GameAction.Kan -> {
                val payerIds = context.sourcePlayerId?.let(::listOf)
                    ?: stateAfterAction.players.map { it.id }.filter { it != context.actorPlayerId }
                val payment = if (context.sourcePlayerId != null) OPEN_KAN_PAYMENT else CLOSED_KAN_PAYMENT_PER_PLAYER
                ActionScoring(
                    reasonId = DEBUG_KAN_PAYMENT_REASON_ID,
                    scoreDeltas = payerIds.associateWith { -payment } + (context.actorPlayerId to payment * payerIds.size),
                    potDeposit = 0,
                    tableComponents = ComponentPatch(),
                )
            }
            else -> null
        }
    }

    /** 槓牌收付的原因識別碼。 */
    private val DEBUG_KAN_PAYMENT_REASON_ID: String = MahjongCraftMetadata.id("debug/kan_payment")

    /** 明槓時放槓者付給開槓者的點數。 */
    const val OPEN_KAN_PAYMENT: Int = 1000

    /** 暗槓與加槓時其他每位玩家付給開槓者的點數。 */
    const val CLOSED_KAN_PAYMENT_PER_PLAYER: Int = 500
}
