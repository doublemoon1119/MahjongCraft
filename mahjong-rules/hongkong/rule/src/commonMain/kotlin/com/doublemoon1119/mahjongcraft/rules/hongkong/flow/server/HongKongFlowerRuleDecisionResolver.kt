package com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.accepts
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.TileReplacementFlow
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.WinSettlementScores
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.drawDealerOpeningTile
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongFlowerWinDetail
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongFlowerWin
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedOpeningFlowerWin
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPendingFlower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongTableComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.uuid.Uuid

/**
 * 香港麻將的補花流程，途中可以詢問是否花糊。
 *
 * - 開局由莊家起輪流，每人把手上的花牌一次補完，補到的花牌下一輪再補。全部補完後各家一起理牌。
 * - 牌局中摸到花牌時，補到不是花牌為止。
 * - 亮出第七或第八張花牌後先詢問是否花糊，放棄才補牌。開局補花時只詢問莊家。
 * - 閒家開局補花後已有七張以上的花牌時，輪到他第一次摸牌前才詢問，放棄就照常摸牌。在那之前上、碰、槓過就不詢問。
 * - 牌牆沒有牌可以補時流局。
 */
object HongKongFlowerRuleDecisionResolver : RuleDecisionResolver {
    override val ruleModuleId: String = HongKongRuleModuleIds.HONG_KONG

    override fun begin(
        timing: RuleDecisionTiming,
        tableState: TableState,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionStep? {
        if (ruleModule.config !is HongKongRuleConfig) return null
        return when (timing) {
            RuleDecisionTiming.ROUND_START -> RuleDecisionStep(HongKongFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS, 0, emptyMap()).takeIf {
                tableState.players.any { player -> player.hand.standingTiles.any { HongKongTileTypes.isFlower(it.tile) } }
            }
            RuleDecisionTiming.DRAW_FOLLOW_UP -> when {
                tableState.components[HongKongTableComponents.PENDING_FLOWER] != null -> RuleDecisionStep(HongKongFlowerRuleDecisionIds.PROCESS_DRAWN_FLOWER, 0, emptyMap())
                canWinBeforeFirstDraw(tableState) -> flowerWinStep(tableState, tableState.currentPlayer.id, stepIndex = 0)
                else -> null
            }
            else -> null
        }
    }

    override fun accepts(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        submission: RuleDecisionSubmission,
        ruleModule: MahjongRuleModule<*>,
    ): Boolean = decision.inputSpecsByPlayerId[playerId]?.accepts(submission) == true

    /** 逾時視為放棄花糊，繼續補花。 */
    override fun fallbackSubmission(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionSubmission = RuleDecisionSubmission.Choice(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN)

    override fun resolve(
        tableState: TableState,
        decision: PendingRuleDecision,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionResolution {
        val isOpening = decision.timing == RuleDecisionTiming.ROUND_START
        if (decision.stepId == HongKongFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS) {
            val drawn = tableState.drawDealerOpeningTile(ruleModule)
            val before = listOfNotNull(drawn?.let { TableStep(it.tableState, emptyList()) })
            return replace(drawn?.tableState ?: tableState, isOpening, TileReplacementRounds.Position.START, decision.stepIndex, before)
        }
        val pending = tableState.components[HongKongTableComponents.PENDING_FLOWER] ?: return resolveBeforeFirstDraw(tableState, decision)
        return when (decision.stepId) {
            HongKongFlowerRuleDecisionIds.PROCESS_DRAWN_FLOWER -> if (HongKongFlowerReplacement.canWin(tableState, pending.playerId)) {
                RuleDecisionResolution(tableState = tableState, nextStep = flowerWinStep(tableState, pending.playerId, decision.stepIndex + 1))
            } else {
                resume(tableState, pending, isOpening, decision.stepIndex)
            }
            HongKongFlowerRuleDecisionIds.FLOWER_WIN -> {
                val submission = decision.submissionsByPlayerId.getValue(pending.playerId) as RuleDecisionSubmission.Choice
                if (submission.optionId == PublicGameActionIds.TSUMO) win(tableState, pending.playerId, isOpening) else resume(tableState, pending, isOpening, decision.stepIndex)
            }
            else -> error("Unknown Hong Kong flower step: ${decision.stepId}")
        }
    }

    /**
     * 判斷輪到的閒家能不能在第一次摸牌前以開局的花牌花糊。
     *
     * @param tableState 目前桌況。
     * @return 等待他第一次摸牌、花牌足夠，而且還沒有放棄過時為 true。
     */
    private fun canWinBeforeFirstDraw(tableState: TableState): Boolean {
        val player = tableState.currentPlayer
        val isFirstDraw = tableState.turnPhase == TurnPhase.AwaitingDraw && player.id != tableState.dealerPlayerId && player.hand.melds.isEmpty() && player.discardPile.entries.isEmpty()
        return isFirstDraw && player.components[HongKongPlayerComponents.PASSED_OPENING_FLOWER_WIN] == null && HongKongFlowerReplacement.canWin(tableState, player.id)
    }

    /**
     * 處理閒家第一次摸牌前的花糊選擇。放棄時記下，之後照常摸牌。
     *
     * @param tableState 目前桌況。
     * @param decision 閒家已回答的選擇。
     * @return 規則流程的結果。
     */
    private fun resolveBeforeFirstDraw(tableState: TableState, decision: PendingRuleDecision): RuleDecisionResolution {
        check(decision.stepId == HongKongFlowerRuleDecisionIds.FLOWER_WIN) { "Hong Kong flower replacement is missing its progress" }
        val (playerId, submission) = decision.submissionsByPlayerId.entries.single()
        if ((submission as RuleDecisionSubmission.Choice).optionId == PublicGameActionIds.TSUMO) return win(tableState, playerId, isOpening = true)
        val players = tableState.players.map { player ->
            if (player.id != playerId) return@map player
            player.copy(components = player.components.with(HongKongPlayerComponents.PASSED_OPENING_FLOWER_WIN, HongKongPassedOpeningFlowerWin))
        }
        return RuleDecisionResolution(tableState = tableState.copy(players = players), nextStep = null)
    }

    /**
     * 從已亮出花牌、尚未補牌的位置繼續補花。
     *
     * @param tableState 目前桌況。
     * @param pending 尚待補牌的進度。
     * @param isOpening 是否為開局補花。
     * @param stepIndex 目前的步驟序號。
     * @return 規則流程的結果。
     */
    private fun resume(
        tableState: TableState,
        pending: HongKongPendingFlower,
        isOpening: Boolean,
        stepIndex: Int,
    ): RuleDecisionResolution {
        val position = TileReplacementRounds.Position(
            playerOrderIndex = replacementOrder(tableState, isOpening).indexOf(pending.playerId),
            replacementsDue = pending.replacementsDue,
            round = pending.round,
        )
        return replace(tableState, isOpening, position, stepIndex, before = emptyList())
    }

    /**
     * 補花到完成、需要詢問花糊，或沒有牌可以補為止。
     *
     * @param tableState 補花前的桌況。
     * @param isOpening 是否為開局補花。
     * @param from 開始或繼續的位置。
     * @param stepIndex 目前的步驟序號。
     * @param before 補花之前已發生的中間步驟。
     * @return 規則流程的結果。
     */
    private fun replace(
        tableState: TableState,
        isOpening: Boolean,
        from: TileReplacementRounds.Position,
        stepIndex: Int,
        before: List<TableStep>,
    ): RuleDecisionResolution {
        val order = replacementOrder(tableState, isOpening)
        val outcome = TileReplacementRounds.process(tableState, order, HongKongFlowerReplacement(order.first()), from)
        val steps = before + TileReplacementFlow.toTableSteps(outcome.steps, HONG_KONG_REVEAL_FLOWER_ACTION)
        val rounds = TileReplacementFlow.toReplacementRounds(outcome.steps)
        return when (outcome) {
            is TileReplacementRounds.Outcome.Completed -> {
                val settled = standing(outcome.tableState, isOpening).withoutPendingFlower()
                val sorting = TableStep(settled, listOf(TableStepEvent.HandsSorted(settled.players.mapTo(mutableSetOf()) { it.id })))
                RuleDecisionResolution(settled, nextStep = null, steps = if (isOpening) steps + sorting else steps, replacementRounds = rounds)
            }
            is TileReplacementRounds.Outcome.Paused -> {
                val pending = HongKongPendingFlower(order[outcome.position.playerOrderIndex], outcome.position.replacementsDue, outcome.position.round)
                val waiting = standing(outcome.tableState, isOpening)
                RuleDecisionResolution(
                    tableState = waiting.copy(components = waiting.components.with(HongKongTableComponents.PENDING_FLOWER, pending)),
                    nextStep = flowerWinStep(waiting, pending.playerId, stepIndex + 1),
                    steps = steps,
                    replacementRounds = rounds,
                )
            }
            is TileReplacementRounds.Outcome.Exhausted -> RuleDecisionResolution(
                tableState = outcome.tableState.withoutPendingFlower().copy(
                    players = outcome.tableState.players.map { it.recordAction(GameAction.ExhaustiveDraw(HongKongExhaustiveDrawReason.NoReplacementTile)) },
                    turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(HongKongExhaustiveDrawReason.NoReplacementTile)),
                ),
                nextStep = null,
                steps = steps,
                replacementRounds = rounds,
            )
        }
    }

    /**
     * 補花的玩家順序。
     *
     * @param tableState 目前桌況。
     * @param isOpening 是否為開局補花。
     * @return 開局時由莊家起依座次排列。牌局中只有目前行動的玩家。
     */
    private fun replacementOrder(tableState: TableState, isOpening: Boolean): List<Uuid> = if (isOpening) TileReplacementFlow.openingOrder(tableState) else listOf(tableState.currentPlayer.id)

    /**
     * 開局補花時，閒家補到的牌併入立牌。莊家保留首次行動所需的摸牌位。
     *
     * @param tableState 補花後的桌況。
     * @param isOpening 是否為開局補花。
     * @return 整理後的桌況。
     */
    private fun standing(tableState: TableState, isOpening: Boolean): TableState = if (isOpening) TileReplacementFlow.withOpeningReplacementsStanding(tableState) else tableState

    /**
     * 建立花糊的詢問。食糊沿用自摸的選項並展示花牌，放棄以一般的跳過呈現。
     *
     * @param tableState 花牌已亮出的桌況。
     * @param playerId 可以花糊的玩家。
     * @param stepIndex 步驟序號。
     * @return 花糊的選擇步驟。
     */
    private fun flowerWinStep(tableState: TableState, playerId: Uuid, stepIndex: Int): RuleDecisionStep {
        val flowerIds = HongKongFlowerReplacement.flowersOf(tableState, playerId).map { it.id }
        val choice = RuleDecisionInputSpec.SingleChoice(
            optionIds = listOf(PublicGameActionIds.TSUMO, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN),
            previewTileIdsByOptionId = mapOf(PublicGameActionIds.TSUMO to flowerIds),
            passOptionId = HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN,
        )
        return RuleDecisionStep(
            stepId = HongKongFlowerRuleDecisionIds.FLOWER_WIN,
            stepIndex = stepIndex,
            inputSpecsByPlayerId = mapOf(playerId to choice),
            timeSource = RuleDecisionTimeSource.ACTION_TIME,
        )
    }

    /**
     * 套用花糊的付分並結束本局。花糊與手牌組成無關，不攤牌。
     *
     * 與自摸一樣宣告食糊，沒有責任玩家，包牌者只以付款原因標示。
     *
     * @param tableState 花牌已亮出、尚未補牌或摸牌的桌況。
     * @param winnerId 食糊的玩家。
     * @param isOpening 花牌是否都在開局時亮出。
     * @return 規則流程的結果。
     */
    private fun win(tableState: TableState, winnerId: Uuid, isOpening: Boolean): RuleDecisionResolution {
        val flowerWin = HongKongFlowerWin.resolve(tableState, winnerId, isOpening)
        val scores = WinSettlementScores.resolve(ruleModuleId, tableState.players, mapOf(winnerId to flowerWin.settlement))
        val winningFlowerId = HongKongFlowerReplacement.flowersOf(tableState, winnerId).last().id
        val settled = tableState.withoutPendingFlower().copy(
            players = tableState.players.map { player ->
                val scored = player.copy(score = scores[player.id] ?: player.score)
                if (player.id == winnerId) scored.recordAction(GameAction.Tsumo) else scored
            },
            turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winnerId))),
        )
        return RuleDecisionResolution(
            tableState = settled,
            nextStep = null,
            steps = listOf(TableStep(settled, listOf(TableStepEvent.ActionDeclared(winnerId, GameAction.Tsumo)))),
            win = RuleDecisionWin(
                outcome = RuleDecisionWinOutcome(
                    outcomeId = HongKongRoundOutcomeIds.FLOWER_WIN,
                    winnerPlayerIds = setOf(winnerId),
                    responsiblePlayerIds = emptySet(),
                    winningTileId = winningFlowerId,
                    revealsWinnerHands = false,
                ),
                scoreDeltas = tableState.players.associate { it.id to (scores[it.id] ?: it.score) - it.score },
                extensionDetail = HongKongFlowerWinDetail(flowerWin.handValue, winningFlowerId, flowerWin.settlement.paymentReasonIdsByPlayerId),
                celebrationCueIds = mapOf(winnerId to HongKongWinCelebrationCueIds.cuesOf(flowerWin.handValue)).filterValues { it.isNotEmpty() },
            ),
        )
    }

    /**
     * 清除已處理完的補花進度。
     *
     * @return 沒有補花進度的桌況。
     */
    private fun TableState.withoutPendingFlower(): TableState = copy(components = components.without(HongKongTableComponents.PENDING_FLOWER))
}
