package com.doublemoon1119.mahjongcraft.rules.riichi.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.PostReactionRoundOutcomeResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.ScoreChanges
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.SettlementExtrasResolver
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.SettlementExtrasOccasion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiFamilyRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds

/**
 * 將日麻流局滿貫判定轉為 Flow 的 win-equivalent round outcome。
 *
 * @property ruleModuleId 套用的日麻系列規則模組（四人或三人）。
 */
class RiichiNagashiManganOutcomeResolver(
    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI,
) : PostReactionRoundOutcomeResolver {
    override val id: String = RiichiRoundOutcomeIds.NAGASHI_MANGAN
    override val priority: Int = 100

    override fun resolve(tableState: TableState, ruleModule: MahjongRuleModule<*>): ResolvedRoundOutcome? {
        val riichiModule = ruleModule as? RiichiFamilyRuleModule<*> ?: return null
        val resolution = riichiModule.resolveNagashiMangan(tableState) ?: return null
        // 比照和牌分配供託與本場；多人成立時候選者從莊家起算排列。
        val extras = resolution.achieverPlayerIds.takeIf { it.isNotEmpty() }?.let { achieverIds ->
            SettlementExtrasResolver.resolve(
                state = tableState,
                module = riichiModule,
                occasion = SettlementExtrasOccasion.WIN,
                candidatePlayerIds = tableState.playersInTurnOrderFrom(tableState.dealerPlayerId, achieverIds),
            )
        }
        val scores = ScoreChanges.apply(
            ruleId = riichiModule.id,
            players = tableState.players,
            tableState.players.associate { player -> player.id to resolution.scoreDeltas.getValue(player.id) },
            extras?.scoreDeltas.orEmpty(),
        )
        val settledState = tableState.copy(
            players = scores.players,
            components = extras?.components ?: tableState.components,
        )
        val dealerId = tableState.dealerPlayerId
        return ResolvedRoundOutcome(
            id = id,
            settledTableState = settledState,
            beneficiaryPlayerIds = resolution.achieverPlayerIds,
            scoreDeltas = scores.deltas,
            stickPotCollectorPlayerIds = extras?.stickPotRecipientIds.orEmpty(),
            transitionDirective = if (dealerId in resolution.achieverPlayerIds) {
                RoundTransitionDirective.RepeatDealer
            } else {
                RoundTransitionDirective.PassToNextSeat
            },
            presentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
        )
    }
}
