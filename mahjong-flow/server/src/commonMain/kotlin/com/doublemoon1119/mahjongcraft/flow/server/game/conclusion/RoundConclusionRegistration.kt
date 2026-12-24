package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.requireConsistentForcedEnd
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.hasSameDecisionBasis
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.wallExhaustionClassification

/**
 * 在權威寫入採用候選對局之前，替結束本局的寫入掛上收尾待完成流程，並檢查本局收尾的待完成流程是否合法。
 *
 * 正式 repository 與測試 repository 共用，在建立歷史事實之前執行。
 *
 * - 同一局從進行中變成「本局已結束」的寫入（本局新結束）：
 *   - 不能同時開著規則選擇視窗，前值的待完成流程只能是沒有或排定的一般流局結算。
 *   - 這筆寫入新寫入了結算摘要時，掛上 [PendingGameTransition.BeginRoundEndDecision]，只接受寫入自己交接結算呈現的
 *     [RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION] 與 [RoundConclusionWriteSource.FORCED_END]；否則掛上
 *     [PendingGameTransition.ConcludeRound]，和牌時附上從這筆寫入推導的 [ConcludedWinBasis]。
 *   - 寫入自己掛上待完成流程時，只接受同筆新寫入摘要的 [PendingGameTransition.BeginRoundEndDecision]，而且只來自
 *     一般流局結算（前值是排定的一般流局結算），或來源是 [RoundConclusionWriteSource.SPECIAL_OUTCOME]（反應後特殊結果直接結束本局）。
 * - 其他寫入新掛上帶實例的待完成流程時，只接受：
 *   - [PendingGameTransition.BeginRoundEndDecision]，而且同筆新寫入了結算摘要：本局已結束時只來自接手
 *     [PendingGameTransition.ConcludeRound] 的補上摘要；本局仍在進行時只來自 [RoundConclusionWriteSource.SPECIAL_OUTCOME]。
 *   - [PendingGameTransition.AwaitContinuationPresentation]，只來自接手同一局 [PendingGameTransition.ConcludeRound] 的和牌續打：
 *     前值以和牌結束、沒有開著的規則選擇；候選回到局中、沒有結算摘要，開著的規則選擇只能是
 *     [RuleDecisionTiming.WIN_CONTINUES]。
 * - 實例編號一律是這筆寫入提交後的決策修訂。
 * - 掛上 [PendingGameTransition.ResolveExhaustedWall] 的寫入只經由 [registerExhaustedWall]，由倉庫在接受命令的牌山摸完回報時呼叫，
 *   而且只差這個待完成流程，見 [ExhaustedWallRecording]。[register] 一律不能新掛上它。
 * - 前值掛著 [PendingGameTransition.ResolveExhaustedWall] 的同一局寫入只接受：
 *   - 保留它，而且不改變決策依據（例如計時與立牌排列）。
 *   - [RoundConclusionWriteSource.SPECIAL_OUTCOME] 換成本局結算後的待完成流程。
 *   - [RoundConclusionWriteSource.EXHAUSTED_WALL_SCHEDULE] 換成 [PendingGameTransition.SettleExhaustiveDraw]。
 *   移除對局與換局的寫入不受限制。
 * - 新建即已結束、換了局的身分卻同時結束本局的寫入一律拒絕。
 * - 強制結束本局（[RoundConclusion.ForcedEnd]）不論哪一筆寫入都要與摘要成對，見 [requireForcedEndPaired]：
 *   只有 [RoundConclusionWriteSource.FORCED_END] 能讓進行中的本局強制結束，而且前值不能有待完成流程；之後的寫入只能保留這一對，
 *   或在終局時清除摘要。
 * - 移除對局不登記。前值已結束的寫入只在新掛上本局結算後的待完成流程時登記，見上一項。
 *
 * 結算摘要必須與本局結束方式一致，且結算分數等於候選桌況的分數：
 *
 * - 和牌結束：分類是和牌，受益人是和牌的贏家。
 * - 流局結束：分類是同一種流局。來源是 [RoundConclusionWriteSource.SPECIAL_OUTCOME] 時，也接受反應後特殊結果的分類
 *   （和牌等價記為和牌，其他記為擴充）。
 * - 強制結束：分類是強制結束。本局未結束時不能寫入強制結束的摘要。
 */
internal object RoundConclusionRegistration {
    /**
     * 登記後要採用的對局與這筆寫入新掛上的待完成流程。
     *
     * @property game 要採用的對局。
     * @property credential 這筆寫入新掛上帶實例的待完成流程。沒有時為 null。
     */
    data class Registered(val game: Game?, val credential: RoundConclusionCredential?)

    /**
     * 登記 [candidate]。
     *
     * @param previous 寫入前的對局。
     * @param candidate 寫入的候選對局。null 代表移除。
     * @param loadGeneration 交易讀到的權威狀態的載入代數，寫進憑據。
     * @param source 這筆寫入的來源。
     * @return 要採用的對局與憑據。
     * @throws RuleContractViolationException 候選不合法時，整筆寫入不採用。
     */
    fun register(
        previous: Game?,
        candidate: Game?,
        loadGeneration: Long,
        source: RoundConclusionWriteSource = RoundConclusionWriteSource.REGULAR,
    ): Registered {
        if (candidate == null) return Registered(null, null)
        requireForcedEndPaired(previous, candidate, source)
        val ended = candidate.tableState.turnPhase is TurnPhase.RoundOver
        if (previous == null) {
            if (ended) violation("A game cannot be created with a concluded round")
            if (candidate.concludedWinSettlement != null) violation("A new game cannot carry a concluded win settlement")
            if (candidate.pendingTransition.hasInstance()) violation("A new game cannot carry a round conclusion transition")
            return Registered(candidate, null)
        }
        val newlyEnded = ended && previous.tableState.turnPhase !is TurnPhase.RoundOver
        if (!candidate.isSameRoundAs(previous)) {
            if (newlyEnded) violation("A write that changes the round identity cannot conclude the round")
            if (candidate.pendingTransition.hasInstance()) violation("A write that changes the round identity cannot carry a round conclusion transition")
            if (candidate.concludedWinSettlement != null) violation("A write that changes the round identity cannot carry a concluded win settlement")
            return Registered(candidate, null)
        }
        if (candidate.pendingTransition is PendingGameTransition.ResolveExhaustedWall && candidate.pendingTransition != previous.pendingTransition) {
            violation("Only an exhausted wall report can record the exhausted wall")
        }
        if (previous.pendingTransition is PendingGameTransition.ResolveExhaustedWall) requireExhaustedWallKept(previous, candidate, source)
        val registered = if (newlyEnded) registerEnd(previous, candidate, source) else candidate
        val settlement = registered.concludedWinSettlement
        if (settlement != null && settlement != previous.concludedWinSettlement) {
            val concludesWin = newlyEnded && (registered.pendingTransition as? PendingGameTransition.ConcludeRound)?.winBasis != null
            if (!concludesWin) violation("Only a write that concludes the round with a win can record its settlement")
        }
        val transition = registered.pendingTransition
        if (!transition.hasInstance() || transition == previous.pendingTransition) return Registered(registered, null)
        if (!newlyEnded) {
            when (transition) {
                is PendingGameTransition.AwaitContinuationPresentation -> requireValidContinuationWait(previous, registered)
                else -> requireValidRoundEndDecision(previous, registered, source)
            }
        }
        return Registered(registered, RoundConclusionCredential.of(registered, loadGeneration))
    }

    /**
     * 確認強制結束本局與它的摘要成對：
     *
     * - 候選本身一致，見 [requireConsistentForcedEnd]。
     * - 來源 [RoundConclusionWriteSource.FORCED_END] 只能讓同一局從進行中變成強制結束。其他來源只能保留前值同一局已有的強制結束。
     *
     * @param previous 寫入前的對局。
     * @param candidate 寫入的候選對局。
     * @param source 這筆寫入的來源。
     */
    private fun requireForcedEndPaired(previous: Game?, candidate: Game, source: RoundConclusionWriteSource) {
        try {
            candidate.requireConsistentForcedEnd()
        } catch (error: IllegalArgumentException) {
            violation(error.message ?: "Inconsistent forced round end")
        }
        val forced = candidate.tableState.isForcedEnd()
        val sameRoundPrevious = previous?.takeIf { candidate.isSameRoundAs(it) }
        val kept = sameRoundPrevious?.tableState?.isForcedEnd() == true
        if (source == RoundConclusionWriteSource.FORCED_END) {
            val forcing = forced && sameRoundPrevious != null && sameRoundPrevious.tableState.turnPhase !is TurnPhase.RoundOver
            if (!forcing) violation("A forced round end write must force a round in progress to end")
        } else if (forced && !kept) {
            violation("Only a forced round end write can force the round to end")
        }
    }

    /** 本局是否以 [RoundConclusion.ForcedEnd] 結束。 */
    private fun TableState.isForcedEnd(): Boolean = (turnPhase as? TurnPhase.RoundOver)?.conclusion == RoundConclusion.ForcedEnd

    /**
     * 登記只記錄牌山已摸完的寫入。
     *
     * @param previous 寫入前的對局。
     * @param candidate 掛上 [PendingGameTransition.ResolveExhaustedWall] 的候選。
     * @param loadGeneration 交易讀到的權威狀態的載入代數，寫進憑據。
     * @return 要採用的對局與它的憑據。
     * @throws RuleContractViolationException 候選不是在 [previous] 上只記錄牌山已摸完的結果時，整筆寫入不採用。
     */
    fun registerExhaustedWall(previous: Game, candidate: Game, loadGeneration: Long): Registered {
        if (!ExhaustedWallRecording.isRecording(previous, candidate)) violation("An exhausted wall report may only record the exhausted wall")
        return Registered(candidate, RoundConclusionCredential.of(candidate, loadGeneration))
    }

    /**
     * 以 [state] 直接取代 [game] 的桌況，其餘欄位不變，除了：
     *
     * - 局序改變時移除屬於舊局、帶實例的待完成流程與 [Game.concludedWinSettlement]。
     * - 同一局內決策依據改變時移除 [PendingGameTransition.ResolveExhaustedWall]，本局依新的桌況繼續；決策依據不變時保留。
     *
     * @param game 目前的對局。
     * @param state 新的桌況。
     * @return 取代後的對局。
     */
    fun replaceTableState(game: Game, state: TableState): Game {
        val replaced = game.copy(tableState = state)
        val stale = state.roundSerial != game.tableState.roundSerial && game.pendingTransition.hasInstance()
        val invalidated = game.pendingTransition is PendingGameTransition.ResolveExhaustedWall && !game.hasSameDecisionBasis(replaced)
        return when {
            stale -> replaced.copy(pendingTransition = null, concludedWinSettlement = null)
            invalidated -> replaced.copy(pendingTransition = null)
            else -> replaced
        }
    }

    /**
     * 替本局新結束的寫入掛上待完成流程。
     *
     * @param previous 本局進行中的前值。
     * @param candidate 本局已結束的候選。
     * @param source 這筆寫入的來源。
     * @return 掛上待完成流程的候選。
     */
    private fun registerEnd(previous: Game, candidate: Game, source: RoundConclusionWriteSource): Game {
        if (candidate.pendingRuleDecision != null) violation("A write that concludes the round cannot open a rule decision window")
        val previousTransition = previous.pendingTransition
        val replacesExhaustedWall = previousTransition is PendingGameTransition.ResolveExhaustedWall && source == RoundConclusionWriteSource.SPECIAL_OUTCOME
        if (previousTransition != null && previousTransition != PendingGameTransition.SettleExhaustiveDraw && !replacesExhaustedWall) {
            violation("A round cannot conclude while ${previousTransition::class.simpleName} is pending")
        }
        val forced = candidate.tableState.isForcedEnd()
        if (forced && previousTransition != null) violation("A round cannot be forced to end while ${previousTransition::class.simpleName} is pending")
        val instance = previous.nextDecisionRevision()
        val newSummary = candidate.roundCompletion?.takeIf { it != previous.roundCompletion }
        val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance)
        return when (val transition = candidate.pendingTransition) {
            null -> if (newSummary != null) {
                if (source != RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION && source != RoundConclusionWriteSource.FORCED_END) {
                    violation("Only a write that hands over its own presentation can conclude the round with a new summary")
                }
                requireConsistentSummary(candidate, newSummary, source)
                candidate.copy(pendingTransition = roundEnd)
            } else {
                if (forced) violation("A forced round end must write its summary in the same write")
                if (candidate.roundCompletion != null) violation("A concluded round without a new summary cannot keep an earlier summary")
                candidate.copy(
                    pendingTransition = PendingGameTransition.ConcludeRound(
                        instance = instance,
                        previousTableState = previous.tableState,
                        winBasis = deriveWinBasis(previous, candidate),
                    ),
                )
            }

            roundEnd -> {
                if (previousTransition != PendingGameTransition.SettleExhaustiveDraw && source != RoundConclusionWriteSource.SPECIAL_OUTCOME) {
                    violation("Only an exhaustive draw settlement or a special outcome can schedule the round end decision while concluding the round")
                }
                if (newSummary == null) violation("A write that schedules the round end decision itself must write a new summary")
                requireConsistentSummary(candidate, newSummary, source)
                candidate
            }

            else -> violation("A write that concludes the round cannot schedule ${transition::class.simpleName}")
        }
    }

    /**
     * 本局不是新結束的寫入新掛上帶實例的待完成流程時，確認它是同筆寫入摘要的本局結算後待完成流程。
     *
     * @param previous 寫入前的對局。
     * @param candidate 新掛上待完成流程的候選。
     * @param source 這筆寫入的來源。
     */
    private fun requireValidRoundEndDecision(previous: Game, candidate: Game, source: RoundConclusionWriteSource) {
        val transition = candidate.pendingTransition
        val summary = candidate.roundCompletion
        val previousTransition = previous.pendingTransition
        val validSource = when (candidate.tableState.turnPhase) {
            is TurnPhase.RoundOver -> previousTransition is PendingGameTransition.ConcludeRound
            else -> (previousTransition == null || previousTransition is PendingGameTransition.ResolveExhaustedWall) &&
                source == RoundConclusionWriteSource.SPECIAL_OUTCOME
        }
        val valid = transition == PendingGameTransition.BeginRoundEndDecision(previous.nextDecisionRevision()) &&
            candidate.pendingRuleDecision == null &&
            summary != null &&
            summary != previous.roundCompletion &&
            validSource
        if (!valid) violation("A round end decision must be scheduled with a newly written summary and the next decision revision")
        requireConsistentSummary(candidate, summary, source)
    }

    /**
     * 前值掛著 [PendingGameTransition.ResolveExhaustedWall] 的同一局寫入，確認它保留這個待完成流程而不改變決策依據，或由接手的來源取代它。
     *
     * @param previous 掛著 [PendingGameTransition.ResolveExhaustedWall] 的前值。
     * @param candidate 同一局的候選。
     * @param source 這筆寫入的來源。
     */
    private fun requireExhaustedWallKept(previous: Game, candidate: Game, source: RoundConclusionWriteSource) {
        val valid = when (candidate.pendingTransition) {
            previous.pendingTransition -> previous.hasSameDecisionBasis(candidate)
            is PendingGameTransition.BeginRoundEndDecision -> source == RoundConclusionWriteSource.SPECIAL_OUTCOME
            PendingGameTransition.SettleExhaustiveDraw -> source == RoundConclusionWriteSource.EXHAUSTED_WALL_SCHEDULE
            else -> false
        }
        if (!valid) violation("A write cannot change the decision basis while the exhausted wall is pending")
    }

    /**
     * 本局不是新結束的寫入新掛上 [PendingGameTransition.AwaitContinuationPresentation] 時，確認它來自和牌後本局繼續。
     *
     * @param previous 寫入前的對局。
     * @param candidate 新掛上待完成流程的候選。
     */
    private fun requireValidContinuationWait(previous: Game, candidate: Game) {
        val window = candidate.pendingRuleDecision
        val wait = candidate.pendingTransition as? PendingGameTransition.AwaitContinuationPresentation
        val winBasis = (previous.pendingTransition as? PendingGameTransition.ConcludeRound)?.winBasis
        val wonTile = wait?.wonTile
        val valid = wait?.instance == previous.nextDecisionRevision() &&
            winBasis != null &&
            (wonTile == null || (wonTile.tileId == winBasis.winningTileId && wonTile.winnerPlayerId in winBasis.winnerPlayerIds)) &&
            previous.pendingRuleDecision == null &&
            (previous.tableState.turnPhase as? TurnPhase.RoundOver)?.conclusion is RoundConclusion.Win &&
            candidate.tableState.turnPhase !is TurnPhase.RoundOver &&
            candidate.roundCompletion == null &&
            (window == null || window.timing == RuleDecisionTiming.WIN_CONTINUES)
        if (!valid) violation("A continuation presentation wait must replace a concluded win that continues the round")
    }

    /**
     * 確認結算摘要與本局結束方式、贏家及候選分數一致。
     *
     * @param candidate 候選對局。
     * @param summary 這筆寫入的結算摘要。
     * @param source 這筆寫入的來源。
     */
    private fun requireConsistentSummary(candidate: Game, summary: RoundCompletionSummary, source: RoundConclusionWriteSource) {
        val conclusion = (candidate.tableState.turnPhase as? TurnPhase.RoundOver)?.conclusion
        val consistent = when (conclusion) {
            is RoundConclusion.Win -> summary.classification == RoundCompletionClassification.WIN && summary.beneficiaryPlayerIds == conclusion.winnerPlayerIds
            is RoundConclusion.ExhaustiveDraw -> summary.classification in drawCompatible(candidate.tableState.wallExhaustionClassification, source)
            is RoundConclusion.AbortiveDraw -> summary.classification in drawCompatible(RoundCompletionClassification.ABORTIVE_DRAW, source)
            RoundConclusion.ForcedEnd -> summary.classification == RoundCompletionClassification.FORCED_END
            null -> summary.classification != RoundCompletionClassification.FORCED_END
        }
        if (!consistent) violation("The round completion summary does not match how the round concluded")
        if (summary.settledScoresByPlayerId != candidate.tableState.players.associate { it.id to it.score }) {
            violation("The round completion summary does not match the settled scores")
        }
    }

    /**
     * 流局結束時可接受的摘要分類。
     *
     * @param draw 同一種流局的分類。
     * @param source 這筆寫入的來源。
     * @return [draw]。反應後特殊結果另加它使用的分類。
     */
    private fun drawCompatible(draw: RoundCompletionClassification, source: RoundConclusionWriteSource): Set<RoundCompletionClassification> = when (source) {
        RoundConclusionWriteSource.REGULAR,
        RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION,
        RoundConclusionWriteSource.EXHAUSTED_WALL_SCHEDULE,
        RoundConclusionWriteSource.FORCED_END,
        -> setOf(draw)
        RoundConclusionWriteSource.SPECIAL_OUTCOME -> setOf(draw, RoundCompletionClassification.WIN, RoundCompletionClassification.EXTENSION)
    }

    /**
     * 從這筆寫入推導和牌依據。不是和牌時為 null。
     *
     * - 規則選擇直接成立的和牌：取它的結果、和牌張與責任人，沒有反應來源。
     * - 其餘：每位贏家的動作紀錄以前值為前綴，最後新增一筆榮和或自摸。
     *   - 前值有待處理的捨牌或搶槓反應時，所有贏家都榮和那張牌，反應來源與責任人是捨牌者或宣告者。
     *   - 沒有時，唯一的贏家自摸前值摸入的牌，而且仍持有它（摸入的位置或手牌中都可以）。
     *
     * @param previous 本局進行中的前值。
     * @param candidate 本局已結束的候選。
     * @return 和牌依據。
     */
    private fun deriveWinBasis(previous: Game, candidate: Game): ConcludedWinBasis? {
        val winners = ((candidate.tableState.turnPhase as TurnPhase.RoundOver).conclusion as? RoundConclusion.Win)?.winnerPlayerIds
            ?: return null
        candidate.ruleDecisionWin?.let { win ->
            if (win.winnerPlayerIds != winners) violation("The rule decision win does not match the winners")
            return ConcludedWinBasis(
                outcomeId = win.outcomeId,
                winnerPlayerIds = winners,
                winningTileId = win.winningTileId,
                reactionSourcePlayerId = null,
                responsiblePlayerIds = win.responsiblePlayerIds,
            )
        }
        val previousState = previous.tableState
        val winActions = winners.associateWith { winnerId ->
            val before = previousState.players.firstOrNull { it.id == winnerId }?.actionHistory.orEmpty()
            val after = candidate.tableState.players.firstOrNull { it.id == winnerId }?.actionHistory.orEmpty()
            if (after.size <= before.size || after.subList(0, before.size) != before) {
                violation("The winner $winnerId has no newly recorded win action")
            }
            after.last()
        }
        val reaction = previousState.pendingReaction?.let { it.discarderId to it.tileId }
            ?: previousState.pendingRobbingReaction?.let { it.declarerId to it.robbedTile.id }
        if (reaction != null) {
            val (sourceId, tileId) = reaction
            if (winActions.values.any { it != GameAction.Ron(tileId) }) violation("Every winner must win on the reacted tile")
            return ConcludedWinBasis(
                outcomeId = BuiltInRoundOutcomeIds.RON,
                winnerPlayerIds = winners,
                winningTileId = tileId,
                reactionSourcePlayerId = sourceId,
                responsiblePlayerIds = setOf(sourceId),
            )
        }
        val (winnerId, action) = winActions.entries.singleOrNull()?.toPair() ?: violation("A win without a reaction must have one winner")
        if (action != GameAction.Tsumo) violation("A win without a reaction must be a tsumo")
        val tileId = previousState.players.first { it.id == winnerId }.hand.lastDrawn?.id ?: violation("The tsumo winner drew no tile")
        val hand = candidate.tableState.players.first { it.id == winnerId }.hand
        if (hand.lastDrawn?.id != tileId && hand.tiles.none { it.id == tileId }) violation("The tsumo winner no longer holds the drawn tile")
        return ConcludedWinBasis(
            outcomeId = BuiltInRoundOutcomeIds.TSUMO,
            winnerPlayerIds = winners,
            winningTileId = tileId,
            reactionSourcePlayerId = null,
            responsiblePlayerIds = emptySet(),
        )
    }

    /**
     * 是否是帶實例的待完成流程。
     *
     * @receiver 待完成流程。
     * @return 是 [PendingGameTransition.Instanced] 時為 true。
     */
    private fun PendingGameTransition?.hasInstance(): Boolean = this is PendingGameTransition.Instanced

    /**
     * 回報候選不合法。
     *
     * @param diagnostic 診斷訊息。
     * @throws RuleContractViolationException 一律丟出。
     */
    private fun violation(diagnostic: String): Nothing = throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, diagnostic)
}
