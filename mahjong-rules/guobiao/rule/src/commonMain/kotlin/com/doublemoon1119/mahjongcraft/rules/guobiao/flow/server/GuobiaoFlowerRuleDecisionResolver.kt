package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.common.game.model.accepts
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.PlayerDraw
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.drawDealerOpeningTile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoOpeningFlowerProgress
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import kotlin.uuid.Uuid

/**
 * 國標麻將的補花流程。
 *
 * - 開局時由莊家起依序補花。補到的花等下一輪再補。
 * - 玩家可以不補花時，開局依同樣的順序逐一詢問持有花牌的玩家。有兩張以上時可以全部補或只補一張，補完一張後
 *   繼續詢問剩下的花。補到的花下一輪再問。選擇留著的玩家開局不再詢問。
 * - 花牌一律自動補時，牌局中摸到花的玩家連續補到不是花牌為止。
 * - 牌牆沒有牌可以補時荒莊。
 */
object GuobiaoFlowerRuleDecisionResolver : RuleDecisionResolver {
    override val ruleModuleId: String = GuobiaoRuleModuleIds.GUOBIAO

    override fun begin(
        timing: RuleDecisionTiming,
        tableState: TableState,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionStep? {
        val config = ruleModule.config as? GuobiaoRuleConfig ?: return null
        return when (timing) {
            RuleDecisionTiming.ROUND_START -> RuleDecisionStep(GuobiaoFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS, 0, emptyMap()).takeIf {
                // 可以不補花時，莊家的第一張牌也屬於開局詢問的範圍，不論其他人起手有沒有花。
                val asked = if (config.canKeepFlowers) tableState.drawDealerOpeningTile(ruleModule)?.tableState ?: tableState else tableState
                asked.players.any { player -> player.hand.standingTiles.any(GuobiaoFlowerReplacement::isSetAside) }
            }

            RuleDecisionTiming.DRAW_FOLLOW_UP -> RuleDecisionStep(GuobiaoFlowerRuleDecisionIds.PROCESS_DRAWN_FLOWER, 0, emptyMap()).takeIf {
                tableState.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT] != null
            }

            else -> null
        }
    }

    /** 只接受被詢問的玩家選擇補花或留著。自動補花的步驟不接受任何提交。 */
    override fun accepts(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        submission: RuleDecisionSubmission,
        ruleModule: MahjongRuleModule<*>,
    ): Boolean = decision.inputSpecsByPlayerId[playerId]?.accepts(submission) == true

    /** 逾時當成跳過，花牌留在手上，輪到自己時還可以補。 */
    override fun fallbackSubmission(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionSubmission = RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)

    override fun resolve(
        tableState: TableState,
        decision: PendingRuleDecision,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionResolution {
        val config = requireNotNull(ruleModule.config as? GuobiaoRuleConfig) { "Guobiao flower flow requires Guobiao config" }
        return when (decision.stepId) {
            GuobiaoFlowerRuleDecisionIds.PROCESS_OPENING_FLOWERS -> if (config.canKeepFlowers) {
                val openingState = tableState.drawDealerOpeningTile(ruleModule)?.tableState
                (openingState ?: tableState).askNextOpeningPlayer(
                    progress = GuobiaoOpeningFlowerProgress(round = 1, keptPlayerIds = emptySet(), deferredFlowerIds = emptySet()),
                    fromOrderIndex = 0,
                    stepIndex = decision.stepIndex + 1,
                    steps = listOfNotNull(openingState?.let { TableStep(it, emptyList()) }),
                )
            } else {
                resolveOpening(tableState, ruleModule)
            }
            GuobiaoFlowerRuleDecisionIds.CHOOSE_OPENING_FLOWERS -> resolveOpeningChoice(tableState, decision)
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
        val outcome = TileReplacementRounds.process(openingState ?: tableState, tableState.openingOrder(), GuobiaoFlowerReplacement)
        val openingSteps = listOfNotNull(openingState?.let { TableStep(it, emptyList()) })
        if (outcome !is TileReplacementRounds.Outcome.Completed) return outcome.toResolution(openingSteps)
        val settled = outcome.copy(tableState = outcome.tableState.withOpeningReplacementsStanding())
        return settled.toResolution(openingSteps, listOf(settled.tableState.sortingStep()))
    }

    /**
     * 套用一位玩家在開局的選擇，再詢問同一位玩家剩下的花或下一位。
     *
     * @param tableState 等待選擇時的桌況。
     * @param decision 已提交的選擇。
     * @return 詢問下一位、開局補花完成或無牌可補的結果。
     */
    private fun resolveOpeningChoice(tableState: TableState, decision: PendingRuleDecision): RuleDecisionResolution {
        val progress = requireNotNull(tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS]) { "Guobiao opening choice is missing its progress" }
        val playerId = decision.participantPlayerIds.single()
        val submission = decision.submissionsByPlayerId.getValue(playerId) as RuleDecisionSubmission.Choice
        val order = tableState.openingOrder()
        val orderIndex = order.indexOf(playerId)
        if (submission.optionId == GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS) {
            return tableState.askNextOpeningPlayer(
                progress = progress.copy(keptPlayerIds = progress.keptPlayerIds + playerId),
                fromOrderIndex = orderIndex,
                stepIndex = decision.stepIndex + 1,
            )
        }
        val askedFlowers = tableState.askableFlowers(playerId, progress)
        val replaced = if (submission.optionId == GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER) askedFlowers.take(1) else askedFlowers
        val outcome = TileReplacementRounds.process(
            tableState = tableState,
            playerOrderIds = order,
            rules = SelectedFlowerReplacement(replaced.mapTo(mutableSetOf()) { it.id }),
            from = TileReplacementRounds.Position(playerOrderIndex = orderIndex, replacementsDue = 0, round = progress.round),
        )
        return when (outcome) {
            is TileReplacementRounds.Outcome.Exhausted -> outcome.toResolution()
            is TileReplacementRounds.Outcome.Paused -> {
                val before = tableState.flowersInHand(playerId).toSet()
                val drawnFlowers = outcome.tableState.flowersInHand(playerId).filterNot { it in before }
                outcome.tableState.withOpeningReplacementsStanding().askNextOpeningPlayer(
                    progress = progress.copy(deferredFlowerIds = progress.deferredFlowerIds + drawnFlowers.map { it.id }),
                    fromOrderIndex = orderIndex,
                    stepIndex = decision.stepIndex + 1,
                    steps = outcome.steps.map { it.toTableStep() },
                    replacementRounds = outcome.steps.toReplacementRounds(),
                )
            }
            is TileReplacementRounds.Outcome.Completed -> error("The asked player holds no flower")
        }
    }

    /**
     * 找出下一位在這一輪還有花可以問、還沒選擇留著的玩家並詢問。這一輪問完後從莊家開始下一輪，
     * 這時才問這一輪補到的花。沒有人要問時結束開局補花，各家一起理牌。
     *
     * @param progress 目前的進度。
     * @param fromOrderIndex 這一輪從莊家起算的第幾位開始找。
     * @param stepIndex 下一個步驟的序號。
     * @param steps 這次已完成的中間步驟。
     * @param replacementRounds 這次已完成的補花紀錄。
     * @return 詢問下一位或開局補花完成的結果。
     */
    private fun TableState.askNextOpeningPlayer(
        progress: GuobiaoOpeningFlowerProgress,
        fromOrderIndex: Int,
        stepIndex: Int,
        steps: List<TableStep> = emptyList(),
        replacementRounds: List<TileReplacementRound> = emptyList(),
    ): RuleDecisionResolution {
        val order = openingOrder()
        val nextThisRound = order.drop(fromOrderIndex).firstOrNull { id -> id !in progress.keptPlayerIds && askableFlowers(id, progress).isNotEmpty() }
        val askedId = nextThisRound ?: order.firstOrNull { id -> id !in progress.keptPlayerIds && flowersInHand(id).isNotEmpty() }
        if (askedId == null) {
            val settled = copy(components = components.without(GuobiaoTableComponents.OPENING_FLOWER_PROGRESS))
            return RuleDecisionResolution(
                tableState = settled,
                nextStep = null,
                steps = steps + settled.sortingStep(),
                replacementRounds = replacementRounds,
            )
        }
        val nextProgress = if (nextThisRound == null) progress.copy(round = progress.round + 1, deferredFlowerIds = emptySet()) else progress
        return RuleDecisionResolution(
            tableState = copy(components = components.with(GuobiaoTableComponents.OPENING_FLOWER_PROGRESS, nextProgress)),
            nextStep = RuleDecisionStep(
                stepId = GuobiaoFlowerRuleDecisionIds.CHOOSE_OPENING_FLOWERS,
                stepIndex = stepIndex,
                inputSpecsByPlayerId = mapOf(
                    pair = askedId to openingChoice(askableFlowers(askedId, nextProgress).map { it.id }),
                ),
                timeSource = RuleDecisionTimeSource.ACTION_TIME,
            ),
            steps = steps,
            replacementRounds = replacementRounds,
        )
    }

    /**
     * 開局詢問一位玩家的選項。只有一張花時，補花不分張數。
     *
     * @param flowerIds 這次詢問的花牌，依手牌順序排列。
     * @return 依顯示順序排列的選項，補一張在全部補之前。留著的選項呈現成一般的跳過。
     */
    private fun openingChoice(flowerIds: List<Uuid>): RuleDecisionInputSpec.SingleChoice {
        val previews = if (flowerIds.size == 1) {
            mapOf(GuobiaoGameAction.RevealFlower.id to flowerIds)
        } else {
            mapOf(
                GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER to flowerIds.take(1),
                GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS to flowerIds,
            )
        }
        return RuleDecisionInputSpec.SingleChoice(
            optionIds = previews.keys.toList() + GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS,
            previewTileIdsByOptionId = previews,
            passOptionId = GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS,
        )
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
            tableState = settledState.copy(
                components = settledState.components
                    .without(GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT)
                    .without(GuobiaoTableComponents.OPENING_FLOWER_PROGRESS),
            ),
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

    /**
     * 各家一起理牌的中間步驟。
     *
     * @return 理牌後的桌況與理牌事件。
     */
    private fun TableState.sortingStep(): TableStep = TableStep(this, listOf(TableStepEvent.HandsSorted(players.mapTo(mutableSetOf()) { it.id })))

    /**
     * 列出玩家手中的花牌。
     *
     * @param playerId 玩家識別碼。
     * @return 依手牌順序排列的花牌。
     */
    private fun TableState.flowersInHand(playerId: Uuid): List<IdentifiedTile> = players.first { it.id == playerId }.hand.standingTiles.filter(GuobiaoFlowerReplacement::isSetAside)

    /**
     * 列出這一輪可以詢問的花牌，不含這一輪才補到的。
     *
     * @param playerId 玩家識別碼。
     * @param progress 目前的進度。
     * @return 依手牌順序排列的花牌。
     */
    private fun TableState.askableFlowers(playerId: Uuid, progress: GuobiaoOpeningFlowerProgress): List<IdentifiedTile> = flowersInHand(playerId).filterNot { it.id in progress.deferredFlowerIds }

    /**
     * 由莊家起依行牌順序排列玩家。
     *
     * @return 玩家識別碼。
     */
    private fun TableState.openingOrder(): List<Uuid> = players.indices.map { players[(dealerIndex + it) % players.size].id }

    /**
     * 只補指定的花牌，補完就暫停，讓流程繼續詢問。
     *
     * @property flowerIds 要補的花牌。
     */
    private class SelectedFlowerReplacement(private val flowerIds: Set<Uuid>) : TileReplacementRounds.Rules<Unit> {
        override fun isSetAside(tile: IdentifiedTile): Boolean = tile.id in flowerIds

        override fun setAside(tableState: TableState, playerId: Uuid, tile: IdentifiedTile): TableState = GuobiaoFlowerReplacement.setAside(tableState, playerId, tile)

        override fun replace(tableState: TableState, playerId: Uuid, replacementsRemaining: Int): PlayerDraw? = GuobiaoFlowerReplacement.replace(tableState, playerId, replacementsRemaining)

        override fun pauseAfterReplacement(tableState: TableState, playerId: Uuid) = Unit
    }
}
