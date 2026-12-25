package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.round.testWinSettlement
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [RoundConclusionRegistration] 替結束本局的寫入掛上待完成流程、並拒絕不合法組合的測試。 */
class RoundConclusionRegistrationTest {
    /** 第一位玩家自摸前值摸入的牌：掛上帶和牌依據的本局收尾，實例是下一個決策修訂，前值桌況原樣保存。 */
    @Test
    fun `a tsumo end gets a conclude round with a tsumo basis`() {
        val previous = inRound()
        val winner = previous.tableState.players.first()
        val candidate = previous.ended(RoundConclusion.Win(setOf(winner.id))) { if (it.id == winner.id) it.withAction(GameAction.Tsumo) else it }

        val registered = RoundConclusionRegistration.register(previous, candidate, 0L)

        val transition = PendingGameTransition.ConcludeRound(
            instance = REVISION + 1,
            previousTableState = previous.tableState,
            winBasis = ConcludedWinBasis(
                outcomeId = BuiltInRoundOutcomeIds.TSUMO,
                winnerPlayerIds = setOf(winner.id),
                winningTileId = drawnTile.id,
                reactionSourcePlayerId = null,
                responsiblePlayerIds = emptySet(),
            ),
        )
        assertEquals(candidate.copy(pendingTransition = transition), registered.game)
        assertEquals(RoundConclusionCredential.of(candidate.copy(pendingTransition = transition), 0L), registered.credential)
    }

    /**
     * 和牌時建立的結算只能由以和牌結束本局的寫入記下：
     *
     * - 自摸結束本局的寫入可以記下，與本局收尾一起保存。
     * - 流局結束、本局進行中的寫入，或本局已結束後的其他寫入都不能記下新的結算。
     */
    @Test
    fun `only a write that ends the round with a win records its settlement`() {
        val previous = inRound()
        val winner = previous.tableState.players.first()
        val settlement = testWinSettlement(previous.tableState, "test:rule", outcomeId = BuiltInRoundOutcomeIds.TSUMO)
        val won = previous.ended(RoundConclusion.Win(setOf(winner.id))) { if (it.id == winner.id) it.withAction(GameAction.Tsumo) else it }

        val registered = assertNotNullGame(RoundConclusionRegistration.register(previous, won.copy(concludedWinSettlement = settlement), 0L).game)

        assertEquals(settlement, registered.concludedWinSettlement)
        assertIs<PendingGameTransition.ConcludeRound>(registered.pendingTransition)
        assertViolation(previous, previous.ended(abortive).copy(concludedWinSettlement = settlement))
        assertViolation(previous, previous.copy(concludedWinSettlement = settlement))
        assertViolation(registered.copy(concludedWinSettlement = null), registered)
    }

    /** 兩家榮和同一張捨牌：和牌依據的反應來源與責任人都是捨牌者。 */
    @Test
    fun `a ron end records the discarder as source and responsible`() {
        val base = inRound()
        val (discarder, first, second) = base.tableState.players
        val reacted = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val previous = base.copy(
            tableState = base.tableState.copy(
                turnPhase = TurnPhase.AwaitingDiscardReaction(
                    reaction = PendingReaction(
                        discarderId = discarder.id,
                        tileId = reacted.id,
                        eligiblePlayerIds = setOf(first.id, second.id),
                        ronPlayerIds = setOf(first.id, second.id),
                        id = Uuid.random(),
                    ),
                ),
            ),
        )
        val winners = setOf(first.id, second.id)
        val candidate = previous.ended(RoundConclusion.Win(winners)) { if (it.id in winners) it.withAction(GameAction.Ron(reacted.id)) else it }

        val transition = RoundConclusionRegistration.register(previous, candidate, 0L).game?.pendingTransition

        assertEquals(
            expected = ConcludedWinBasis(
                outcomeId = BuiltInRoundOutcomeIds.RON,
                winnerPlayerIds = winners,
                winningTileId = reacted.id,
                reactionSourcePlayerId = discarder.id,
                responsiblePlayerIds = setOf(discarder.id),
            ),
            actual = assertIs<PendingGameTransition.ConcludeRound>(transition).winBasis,
        )
    }

    /** 沒有摘要的流局：掛上沒有和牌依據的本局收尾。 */
    @Test
    fun `a draw without a summary gets a conclude round without a basis`() {
        val previous = inRound()

        val registered = RoundConclusionRegistration.register(previous, previous.ended(abortive), 0L)

        assertEquals(PendingGameTransition.ConcludeRound(REVISION + 1, previous.tableState, null), registered.game?.pendingTransition)
    }

    /** 途中流局宣告同筆寫入結算摘要：直接掛上本局結算後的待完成流程；其他來源不能這樣結束本局。 */
    @Test
    fun `a draw with a summary gets the round end decision`() {
        val previous = inRound()
        val ended = previous.ended(abortive)
        val summarized = ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.ABORTIVE_DRAW))

        val registered = RoundConclusionRegistration.register(previous, summarized, 0L, RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION)

        assertEquals(PendingGameTransition.BeginRoundEndDecision(REVISION + 1), registered.game?.pendingTransition)
        assertEquals(REVISION + 1, registered.credential?.instance)
        (RoundConclusionWriteSource.entries - RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION).forEach { source -> assertViolation(previous, summarized, source) }
    }

    /**
     * 強制結束本局的寫入同筆寫入強制結束摘要：掛上本局結算後的待完成流程。其他來源、沒有摘要、摘要分類不符、前值有待完成流程，
     * 或其他結束方式帶強制結束摘要時一律拒絕。
     */
    @Test
    fun `a forced round end gets the round end decision only from its own write`() {
        val previous = inRound()
        val ended = previous.ended(RoundConclusion.ForcedEnd)
        val summarized = ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.FORCED_END))

        val registered = RoundConclusionRegistration.register(previous, summarized, 0L, RoundConclusionWriteSource.FORCED_END)

        assertEquals(PendingGameTransition.BeginRoundEndDecision(REVISION + 1), registered.game?.pendingTransition)
        assertEquals(REVISION + 1, registered.credential?.instance)
        (RoundConclusionWriteSource.entries - RoundConclusionWriteSource.FORCED_END).forEach { source -> assertViolation(previous, summarized, source) }
        assertViolation(previous, ended, RoundConclusionWriteSource.FORCED_END)
        assertViolation(previous, ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.ABORTIVE_DRAW)), RoundConclusionWriteSource.FORCED_END)
        val scheduled = previous.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        assertViolation(scheduled, summarized.copy(pendingTransition = null), RoundConclusionWriteSource.FORCED_END)
        val abortiveWithForcedSummary = previous.ended(abortive).let { it.copy(roundCompletion = it.summary(RoundCompletionClassification.FORCED_END)) }
        assertViolation(previous, abortiveWithForcedSummary, RoundConclusionWriteSource.ABORTIVE_DRAW_DECLARATION)
        assertViolation(previous, abortiveWithForcedSummary, RoundConclusionWriteSource.FORCED_END)
        val inRoundWithForcedSummary = previous.copy(
            pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1),
            roundCompletion = previous.summary(RoundCompletionClassification.FORCED_END),
        )
        assertViolation(previous, inRoundWithForcedSummary, RoundConclusionWriteSource.SPECIAL_OUTCOME)
    }

    /**
     * 不改變待完成流程的寫入也不能繞過強制結束的成對檢查：不能把強制結束的摘要掛到進行中的局，也不能把已結束的流局改成強制結束。
     * 已強制結束的同一局可以保留這一對，終局時可以清除摘要；改動摘要分數、終局卻留著換局流程、把莊交給現任莊家都不行。
     */
    @Test
    fun `writes that keep the transition cannot introduce a forced round end`() {
        val live = inRound()
        assertViolation(live, live.copy(roundCompletion = live.summary(RoundCompletionClassification.FORCED_END)))
        val drawn = live.ended(abortive).let {
            it.copy(roundCompletion = it.summary(RoundCompletionClassification.ABORTIVE_DRAW), pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION))
        }
        val forcedOverDraw = drawn.copy(
            tableState = drawn.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ForcedEnd)),
            roundCompletion = drawn.summary(RoundCompletionClassification.FORCED_END),
        )
        RoundConclusionWriteSource.entries.forEach { source -> assertViolation(drawn, forcedOverDraw, source) }

        val forced = live.ended(RoundConclusion.ForcedEnd).let {
            it.copy(roundCompletion = it.summary(RoundCompletionClassification.FORCED_END), pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION))
        }
        val advancing = forced.copy(pendingTransition = PendingGameTransition.AdvanceRound)
        assertEquals(advancing, RoundConclusionRegistration.register(forced, advancing, 0L).game)
        val matchOver = advancing.copy(isMatchOver = true, roundCompletion = null, pendingTransition = PendingGameTransition.ReturnToRoom)
        assertEquals(matchOver, RoundConclusionRegistration.register(advancing, matchOver, 0L).game)
        assertViolation(advancing, advancing.copy(roundCompletion = null))
        assertViolation(forced, advancing, RoundConclusionWriteSource.FORCED_END)
        val summary = checkNotNull(advancing.roundCompletion)
        assertViolation(advancing, advancing.copy(roundCompletion = summary.copy(settledScoresByPlayerId = summary.settledScoresByPlayerId.mapValues { (_, score) -> score + 1 })))
        assertViolation(advancing, advancing.copy(isMatchOver = true, roundCompletion = null))
        val toCurrentDealer = live.ended(RoundConclusion.ForcedEnd).let {
            it.copy(roundCompletion = it.summary(RoundCompletionClassification.FORCED_END).copy(transitionDirective = RoundTransitionDirective.PassTo(it.tableState.dealerPlayerId)))
        }
        assertViolation(live, toCurrentDealer, RoundConclusionWriteSource.FORCED_END)
    }

    /** 排定的一般流局結算換成本局結算後的待完成流程，只接受同筆寫入的摘要。 */
    @Test
    fun `the exhaustive draw settlement may schedule the round end decision itself`() {
        val previous = inRound().copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        val ended = previous.ended(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet()))
            .copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1))

        val registered = RoundConclusionRegistration.register(previous, ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.EXHAUSTIVE_DRAW)), 0L)

        assertEquals(PendingGameTransition.BeginRoundEndDecision(REVISION + 1), registered.credential?.transition)
        assertViolation(previous, ended)
    }

    /**
     * 反應後特殊結果直接結束本局時，同筆寫入摘要與本局結算後的待完成流程，照樣登記。
     * 前值不是排定的一般流局結算的一般寫入，帶著同樣合法的摘要也拒絕。
     */
    @Test
    fun `a special outcome may end the round with its own round end decision`() {
        val previous = inRound()
        val ended = previous.ended(abortive).copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1))
        val candidate = ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.ABORTIVE_DRAW))

        val registered = RoundConclusionRegistration.register(previous, candidate, 0L, RoundConclusionWriteSource.SPECIAL_OUTCOME)

        assertEquals(REVISION + 1, registered.credential?.instance)
        assertViolation(previous, candidate)
    }

    /** 自摸的贏家把摸入的牌理進手牌後，仍算持有那張牌。 */
    @Test
    fun `a tsumo winner may hold the drawn tile among the hand tiles`() {
        val previous = inRound()
        val winner = previous.tableState.players.first()
        val candidate = previous.ended(RoundConclusion.Win(setOf(winner.id))) {
            if (it.id == winner.id) it.withAction(GameAction.Tsumo).copy(hand = Hand(tiles = listOf(drawnTile))) else it
        }

        val transition = RoundConclusionRegistration.register(previous, candidate, 0L).game?.pendingTransition

        assertEquals(drawnTile.id, assertIs<PendingGameTransition.ConcludeRound>(transition).winBasis?.winningTileId)
        assertViolation(previous, candidate.copy(tableState = candidate.tableState.copy(players = candidate.tableState.players.map { if (it.id == winner.id) it.copy(hand = Hand()) else it })))
    }

    /** 反應完成後的特殊結果：本局還沒結束時，同筆寫入摘要與下一個修訂的本局結算後待完成流程才登記。 */
    @Test
    fun `an in-round write may schedule the round end decision with its summary`() {
        val previous = inRound()
        val scheduled = previous.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1))
        val summary = scheduled.summary(classification = RoundCompletionClassification.ABORTIVE_DRAW)

        val special = RoundConclusionWriteSource.SPECIAL_OUTCOME
        assertEquals(REVISION + 1, RoundConclusionRegistration.register(previous, scheduled.copy(roundCompletion = summary), 0L, special).credential?.instance)
        assertViolation(previous, scheduled.copy(roundCompletion = summary))
        assertViolation(previous, scheduled, special)
        assertViolation(previous.copy(roundCompletion = summary), scheduled.copy(roundCompletion = summary), special)
        assertViolation(previous, previous.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION), roundCompletion = summary), special)
        assertViolation(previous, previous.copy(pendingTransition = PendingGameTransition.ConcludeRound(REVISION + 1, previous.tableState, null)), special)
    }

    /**
     * 接手和牌結束的本局收尾、判定本局繼續的寫入：回到局中並掛上下一個修訂的續打等待，可同時開著續打的規則選擇。
     * 其他來源或形狀一律拒絕。
     */
    @Test
    fun `a continuing win may wait for its presentation`() {
        val previous = inRound()
        val winner = previous.tableState.players.first()
        val won = previous.ended(RoundConclusion.Win(setOf(winner.id))) { if (it.id == winner.id) it.withAction(GameAction.Tsumo) else it }
        val concluded = checkNotNull(RoundConclusionRegistration.register(previous, won, 0L).game).copy(decisionRevision = REVISION + 1)
        val wait = PendingGameTransition.AwaitContinuationPresentation(REVISION + 2)
        val continued = concluded.copy(tableState = previous.tableState, pendingTransition = wait)
        val window = PendingRuleDecision(
            id = Uuid.random(),
            timing = RuleDecisionTiming.WIN_CONTINUES,
            step = RuleDecisionStep(stepId = "test:window", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        )

        assertEquals(wait, RoundConclusionRegistration.register(concluded, continued, 0L).credential?.transition)
        assertEquals(wait, RoundConclusionRegistration.register(concluded, continued.copy(pendingRuleDecision = window), 0L).credential?.transition)
        val wonTileId = checkNotNull(assertIs<PendingGameTransition.ConcludeRound>(concluded.pendingTransition).winBasis).winningTileId
        val move = WonTileMove(tileId = wonTileId, winnerPlayerId = winner.id, areaId = "test:won_tiles")
        val moving = wait.copy(wonTile = move)
        assertEquals(moving, RoundConclusionRegistration.register(concluded, continued.copy(pendingTransition = moving), 0L).credential?.transition)
        listOf(move.copy(tileId = Uuid.random()), move.copy(winnerPlayerId = previous.tableState.players.last().id)).forEach { invalid ->
            assertViolation(concluded, continued.copy(pendingTransition = wait.copy(wonTile = invalid)))
        }
        assertViolation(concluded, continued.copy(pendingRuleDecision = window.copy(timing = RuleDecisionTiming.ROUND_END)))
        assertViolation(concluded, continued.copy(roundCompletion = continued.summary(RoundCompletionClassification.WIN)))
        assertViolation(concluded, continued.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(REVISION + 1)))
        assertViolation(concluded, concluded.copy(pendingTransition = wait))
        assertViolation(concluded, continued.copy(tableState = continued.tableState.copy(roundSerial = continued.tableState.roundSerial + 1)))
        assertViolation(previous, previous.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(REVISION + 1)))
        val drawn = checkNotNull(RoundConclusionRegistration.register(previous, previous.ended(abortive), 0L).game).copy(decisionRevision = REVISION + 1)
        assertViolation(drawn, drawn.copy(tableState = previous.tableState, pendingTransition = wait))
        assertViolation(concluded.copy(pendingRuleDecision = window), continued)
    }

    /** 已經掛著同一個待完成流程的寫入不再登記。 */
    @Test
    fun `an unchanged transition is not registered again`() {
        val previous = inRound()
        val concluded = assertNotNullGame(RoundConclusionRegistration.register(previous, previous.ended(abortive), 0L).game)

        val registered = RoundConclusionRegistration.register(concluded, concluded.copy(decisionRevision = REVISION + 1), 0L)

        assertNull(registered.credential)
    }

    /** 不合法的結束寫入一律拒絕。 */
    @Test
    fun `illegal round ends are rejected`() {
        val previous = inRound()
        val window = PendingRuleDecision(
            id = Uuid.random(),
            timing = RuleDecisionTiming.entries.first(),
            step = RuleDecisionStep(stepId = "test:window", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        )
        val ended = previous.ended(abortive)
        val winner = previous.tableState.players.first()

        assertViolation(null, ended)
        assertViolation(previous, ended.copy(pendingRuleDecision = window))
        assertViolation(previous.copy(pendingTransition = PendingGameTransition.AdvanceRound), ended.copy(pendingTransition = PendingGameTransition.AdvanceRound))
        assertViolation(previous, ended.copy(tableState = ended.tableState.copy(roundSerial = ended.tableState.roundSerial + 1)))
        assertViolation(previous, ended.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1)))
        assertViolation(previous, ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.EXHAUSTIVE_DRAW)))
        val drawSummary = ended.summary(RoundCompletionClassification.ABORTIVE_DRAW)
        assertViolation(previous, ended.copy(roundCompletion = drawSummary.copy(settledScoresByPlayerId = drawSummary.settledScoresByPlayerId.mapValues { it.value + 1 })))
        assertViolation(previous, previous.ended(RoundConclusion.Win(setOf(winner.id))))
        assertViolation(previous, previous.ended(RoundConclusion.Win(setOf(winner.id))) { if (it.id == winner.id) it.withAction(GameAction.Ron(drawnTile.id)) else it })
    }

    /** 直接取代桌況時，局序改變就移除舊局帶實例的待完成流程；同一局或其他待完成流程保留。 */
    @Test
    fun `replacing the table drops a stale round conclusion`() {
        val previous = inRound()
        val concluded = checkNotNull(RoundConclusionRegistration.register(previous, previous.ended(abortive), 0L).game)
        val nextRound = concluded.tableState.copy(roundSerial = concluded.tableState.roundSerial + 1, turnPhase = TurnPhase.AwaitingAction)

        assertNull(RoundConclusionRegistration.replaceTableState(concluded, nextRound).pendingTransition)
        assertEquals(concluded.pendingTransition, RoundConclusionRegistration.replaceTableState(concluded, concluded.tableState).pendingTransition)
        val advancing = concluded.copy(pendingTransition = PendingGameTransition.AdvanceRound)
        assertEquals(PendingGameTransition.AdvanceRound, RoundConclusionRegistration.replaceTableState(advancing, nextRound).pendingTransition)
    }

    /** 決策修訂用完時整筆寫入失敗，不登記也不回傳部分結果。 */
    @Test
    fun `an exhausted decision revision fails the write`() {
        val previous = inRound().copy(decisionRevision = Long.MAX_VALUE)

        assertFailsWith<IllegalStateException> { RoundConclusionRegistration.register(previous, previous.ended(abortive), 0L) }
    }

    /** 牌山摸完的回報只在本局進行中的對局上掛上下一個修訂的意圖，其他內容不變；任何來源的一般登記都不能掛上意圖。 */
    @Test
    fun `an exhausted wall report records only the intent`() {
        val previous = inRound()
        val recorded = previous.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(REVISION + 1))

        assertEquals(RoundConclusionCredential.of(recorded, 0L), RoundConclusionRegistration.registerExhaustedWall(previous, recorded, 0L).credential)
        RoundConclusionWriteSource.entries.forEach { source -> assertViolation(previous, recorded, source) }
        assertReportViolation(previous, recorded.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(REVISION)))
        assertReportViolation(previous, recorded.copy(tableState = recorded.tableState.copy(currentPlayerIndex = 1)))
        assertReportViolation(previous, previous)
        assertReportViolation(previous, recorded.copy(tableState = recorded.tableState.copy(roundSerial = recorded.tableState.roundSerial + 1)))
        val ended = previous.ended(abortive)
        assertReportViolation(ended, ended.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(REVISION + 1)))
    }

    /**
     * 掛著牌山摸完意圖的同一局只接受：
     *
     * - 保留意圖、只改立牌排列的寫入。
     * - 排定一般流局結算的寫入把意圖換成一般流局結算。
     * - 特殊結果的寫入同筆寫入摘要與本局結算後的待完成流程，本局可同時結束。
     *
     * 改變決策內容、移除意圖，或由其他來源做上述替換都拒絕。
     */
    @Test
    fun `a pending exhausted wall keeps only writes that keep the decision`() {
        val held = exhaustedWallHeld()
        val schedule = RoundConclusionWriteSource.EXHAUSTED_WALL_SCHEDULE
        val special = RoundConclusionWriteSource.SPECIAL_OUTCOME
        val settle = held.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        val decided = held.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1))
        val ended = held.ended(abortive).copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(REVISION + 1))

        assertEquals(held.sorted(), RoundConclusionRegistration.register(held, held.sorted(), 0L).game)
        assertEquals(settle, RoundConclusionRegistration.register(held, settle, 0L, schedule).game)
        assertEquals(REVISION + 1, RoundConclusionRegistration.register(held, decided.copy(roundCompletion = decided.summary(RoundCompletionClassification.ABORTIVE_DRAW)), 0L, special).credential?.instance)
        assertEquals(REVISION + 1, RoundConclusionRegistration.register(held, ended.copy(roundCompletion = ended.summary(RoundCompletionClassification.ABORTIVE_DRAW)), 0L, special).credential?.instance)
        assertViolation(held, held.copy(tableState = held.tableState.copy(currentPlayerIndex = 1)))
        assertViolation(held, held.copy(pendingTransition = null))
        assertViolation(held, settle)
        assertViolation(held, settle, special)
        assertViolation(held, decided.copy(roundCompletion = decided.summary(RoundCompletionClassification.ABORTIVE_DRAW)))
        assertViolation(held, decided.copy(roundCompletion = decided.summary(RoundCompletionClassification.ABORTIVE_DRAW)), schedule)
        assertViolation(held, held.ended(abortive))
    }

    /** 直接取代桌況時，決策依據改變就移除牌山摸完的意圖；只改立牌排列時保留。 */
    @Test
    fun `replacing the table drops the exhausted wall only when the decision changes`() {
        val held = exhaustedWallHeld()

        assertNull(RoundConclusionRegistration.replaceTableState(held, held.tableState.copy(currentPlayerIndex = 1)).pendingTransition)
        assertEquals(held.sorted(), RoundConclusionRegistration.replaceTableState(held, held.sorted().tableState))
    }

    /**
     * 本局進行中、第二位玩家有兩張立牌，並掛著這個修訂的牌山摸完意圖的對局。
     *
     * @return 對局。
     */
    private fun exhaustedWallHeld(): Game {
        val base = inRound()
        val tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.South), FakeIdentifiedTileFactory.create(Tile.Honor.West))
        return base.copy(
            tableState = base.tableState.copy(players = base.tableState.players.mapIndexed { index, player -> if (index == 1) player.copy(hand = Hand(tiles = tiles)) else player }),
            pendingTransition = PendingGameTransition.ResolveExhaustedWall(REVISION),
        )
    }

    /**
     * 把第二位玩家的立牌倒過來排。
     *
     * @receiver 對局。
     * @return 只差立牌排列的對局。
     */
    private fun Game.sorted(): Game = copy(
        tableState = tableState.copy(players = tableState.players.mapIndexed { index, player -> if (index == 1) player.copy(hand = player.hand.copy(tiles = player.hand.tiles.reversed())) else player }),
    )

    /**
     * 確認登記拒絕 [candidate]。
     *
     * @param previous 寫入前的對局。
     * @param candidate 候選對局。
     * @param source 這筆寫入的來源。
     */
    private fun assertViolation(previous: Game?, candidate: Game, source: RoundConclusionWriteSource = RoundConclusionWriteSource.REGULAR) {
        assertFailsWith<RuleContractViolationException> { RoundConclusionRegistration.register(previous, candidate, 0L, source) }
    }

    /**
     * 確認牌山摸完的回報登記拒絕 [candidate]。
     *
     * @param previous 寫入前的對局。
     * @param candidate 回報的候選。
     */
    private fun assertReportViolation(previous: Game, candidate: Game) {
        assertFailsWith<RuleContractViolationException> { RoundConclusionRegistration.registerExhaustedWall(previous, candidate, 0L) }
    }

    /**
     * 確認登記後的對局存在。
     *
     * @param game 登記後的對局。
     * @return 同一個對局。
     */
    private fun assertNotNullGame(game: Game?): Game = checkNotNull(game)

    /**
     * 本局進行中、第一位玩家剛摸入 [drawnTile] 的對局。
     *
     * @return 對局。
     */
    private fun inRound(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = Wind.entries.mapIndexed { index, wind ->
                val player = FakeMahjongPlayerFactory.create(wind).copy(score = 25000 + index)
                if (index == 0) player.copy(hand = Hand(lastDrawn = drawnTile)) else player
            },
            config = RiichiRuleConfig(),
        ).copy(roundSerial = 3),
        flowConfig = GameFlowConfig(),
        openingGeneration = 2L,
        decisionRevision = REVISION,
    )

    /**
     * 以 [conclusion] 結束本局的候選。
     *
     * @receiver 本局進行中的對局。
     * @param conclusion 結束方式。
     * @param player 調整每位玩家。
     * @return 候選對局。
     */
    private fun Game.ended(conclusion: RoundConclusion, player: (MahjongPlayer) -> MahjongPlayer = { it }): Game = copy(
        tableState = tableState.copy(turnPhase = TurnPhase.RoundOver(conclusion), players = tableState.players.map(player)),
    )

    /**
     * 在動作紀錄最後加上 [action]。
     *
     * @receiver 玩家。
     * @param action 動作。
     * @return 玩家。
     */
    private fun MahjongPlayer.withAction(action: GameAction): MahjongPlayer = copy(actionHistory = actionHistory + action)

    /**
     * 與候選分數一致的結算摘要。
     *
     * @receiver 候選對局。
     * @param classification 分類。
     * @return 摘要。
     */
    private fun Game.summary(classification: RoundCompletionClassification): RoundCompletionSummary = RoundCompletionSummary(
        outcomeId = if (classification == RoundCompletionClassification.FORCED_END) RoundConclusion.ForcedEnd.OUTCOME_ID else "test:outcome",
        classification = classification,
        beneficiaryPlayerIds = emptySet(),
        transitionDirective = RoundTransitionDirective.PassToNextSeat,
        settledScoresByPlayerId = tableState.players.associate { it.id to it.score },
        nextComboCountOverride = null,
    )

    private companion object {
        /** 前值的決策修訂。 */
        const val REVISION = 7L

        /** 第一位玩家摸入的牌。 */
        val drawnTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)

        /** 測試用的途中流局。 */
        val abortive = RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)
    }
}
