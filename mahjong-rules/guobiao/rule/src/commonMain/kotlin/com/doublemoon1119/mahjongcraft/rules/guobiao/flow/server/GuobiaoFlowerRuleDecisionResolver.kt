package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.drawDealerOpeningTile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import kotlin.uuid.Uuid

/**
 * 國標麻將的自動補花流程，不需要玩家選擇。
 *
 * - 開局時由莊家起依序補花。補到的花等下一輪再補。
 * - 牌局中摸到花時，只有摸牌者連續補到不是花牌為止。
 * - 牌牆沒有牌可以補時荒莊。
 */
object GuobiaoFlowerRuleDecisionResolver : RuleDecisionResolver {
    override val ruleModuleId: String = GuobiaoRuleModuleIds.GUOBIAO

    override fun begin(
        timing: RuleDecisionTiming,
        tableState: TableState,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionStep? {
        if (ruleModule.config !is GuobiaoRuleConfig) return null
        return when (timing) {
            RuleDecisionTiming.ROUND_START -> RuleDecisionStep(GuobiaoFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS, 0, emptyMap()).takeIf {
                tableState.players.any { player -> player.hand.standingTiles.any(GuobiaoFlowerReplacement::isSetAside) }
            }

            RuleDecisionTiming.DRAW_FOLLOW_UP -> RuleDecisionStep(GuobiaoFlowerRuleDecisionIds.PROCESS_DRAWN_FLOWER, 0, emptyMap()).takeIf {
                tableState.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT] != null
            }

            else -> null
        }
    }

    /** 補花不需要玩家選擇，任何提交都不接受。 */
    override fun accepts(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        submission: RuleDecisionSubmission,
        ruleModule: MahjongRuleModule<*>,
    ): Boolean = false

    override fun fallbackSubmission(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionSubmission = error("Guobiao flower steps never wait for a player")

    override fun resolve(
        tableState: TableState,
        decision: PendingRuleDecision,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionResolution {
        require(ruleModule.config is GuobiaoRuleConfig) { "Guobiao flower flow requires Guobiao config" }
        return when (decision.stepId) {
            GuobiaoFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS -> resolveOpening(tableState, ruleModule)
            GuobiaoFlowerRuleDecisionIds.PROCESS_DRAWN_FLOWER -> resolveDrawnFlower(tableState)
            else -> error("Unknown Guobiao flower step: ${decision.stepId}")
        }
    }

    /**
     * 莊家先摸第一張牌，再由莊家起依序補花。補完後各家一起理牌。
     *
     * @param tableState 發牌後的桌況。
     * @param ruleModule 本局的規則模組。
     * @return 補花完成或無牌可補的結果。
     */
    private fun resolveOpening(tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionResolution {
        val openingState = tableState.drawDealerOpeningTile(ruleModule)?.tableState
        val order = tableState.players.indices.map { tableState.players[(tableState.dealerIndex + it) % tableState.players.size].id }
        val outcome = TileReplacementRounds.process(openingState ?: tableState, order, GuobiaoFlowerReplacement)
        val openingSteps = listOfNotNull(openingState?.let { TableStep(it, emptyList()) })
        if (outcome !is TileReplacementRounds.Outcome.Completed) return outcome.toResolution(openingSteps)
        val settled = outcome.copy(tableState = outcome.tableState.withOpeningReplacementsStanding())
        val sorting = TableStep(settled.tableState, listOf(TableStepEvent.HandsSorted(settled.tableState.players.mapTo(mutableSetOf()) { it.id })))
        return settled.toResolution(openingSteps, listOf(sorting))
    }

    /**
     * 接續一張牌局中摸到、已亮出的花牌。
     *
     * @param tableState 花牌已亮出、尚未補牌的桌況。
     * @return 補花完成或無牌可補的結果。
     */
    private fun resolveDrawnFlower(tableState: TableState): RuleDecisionResolution {
        val pending = requireNotNull(tableState.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT]) { "Guobiao draw follow-up is missing its pending flower" }
        return TileReplacementRounds.process(
            tableState = tableState,
            playerOrderIds = listOf(pending.playerId),
            rules = GuobiaoFlowerReplacement,
            from = TileReplacementRounds.Position(playerOrderIndex = 0, replacementsDue = 1, round = 1),
        ).toResolution()
    }

    /**
     * 將補花結果轉成規則流程的結果。無牌可補時荒莊。
     *
     * @param before 補花前的中間步驟。
     * @param after 補花後的中間步驟。
     * @return 規則流程的結果。
     */
    private fun TileReplacementRounds.Outcome<Nothing>.toResolution(before: List<TableStep> = emptyList(), after: List<TableStep> = emptyList()): RuleDecisionResolution {
        val settledState = when (this) {
            is TileReplacementRounds.Outcome.Completed -> tableState
            is TileReplacementRounds.Outcome.Exhausted -> tableState.copy(
                players = tableState.players.map { it.recordAction(GameAction.ExhaustiveDraw(GuobiaoExhaustiveDrawReason.NoReplacementTile)) },
                turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(GuobiaoExhaustiveDrawReason.NoReplacementTile)),
            )
            is TileReplacementRounds.Outcome.Paused -> error("Guobiao flower replacement never pauses")
        }
        return RuleDecisionResolution(
            tableState = settledState.copy(components = settledState.components.without(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT)),
            nextStep = null,
            steps = before + steps.map { it.toTableStep() } + after,
            replacementRounds = steps.toReplacementRounds(),
        )
    }

    /**
     * 將一次亮花或補牌轉成中間步驟。每次亮花都宣告一次補花，不論亮出幾張。
     *
     * @return 中間步驟。
     */
    private fun TileReplacementRounds.Step.toTableStep(): TableStep = TableStep(
        tableState = tableState,
        events = when (this) {
            is TileReplacementRounds.Step.SetAside -> listOf(TableStepEvent.ActionDeclared(playerId, GUOBIAO_REVEAL_FLOWER_ACTION))
            is TileReplacementRounds.Step.Replaced -> emptyList()
        },
    )

    /**
     * 依輪次整理各玩家亮出的花牌。補到的牌不公開，不列入。
     *
     * @return 依輪次排列的補花紀錄。
     */
    private fun List<TileReplacementRounds.Step>.toReplacementRounds(): List<TileReplacementRound> = filterIsInstance<TileReplacementRounds.Step.SetAside>()
        .groupBy { it.round }
        .map { (round, steps) ->
            TileReplacementRound(
                round = round,
                removals = steps.map { step -> TileReplacementRemoval(step.playerId, step.tiles.map { it.id }) },
            )
        }

    /**
     * 將閒家摸牌位上的補牌併入立牌。莊家保留第一次行動的摸牌位。
     *
     * @return 可以開始第一巡的桌況。
     */
    private fun TableState.withOpeningReplacementsStanding(): TableState = copy(
        players = players.map { player ->
            val drawn = player.hand.lastDrawn
            if (player.id == dealerPlayerId || drawn == null) player else player.copy(hand = player.hand.copy(tiles = player.hand.tiles + drawn, lastDrawn = null))
        },
    )
}
