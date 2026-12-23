package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [RuleDecisionWindows] 套用規則選擇結果時的和牌處理。 */
class RuleDecisionWindowsTest {
    private val winner = FakeMahjongPlayerFactory.create()
    private val payer = FakeMahjongPlayerFactory.create()
    private val module = MahjongModuleRegistryImpl().also(::registerBundledRuleModules).getModule(RiichiRuleConfig())
    private val game = Game(
        tableState = FakeRiichiTableStateFactory.create(players = listOf(winner, payer), config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
    )
    private val decision = PendingRuleDecision.open(
        step = RuleDecisionStep(stepId = "test:special_win", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        timing = RuleDecisionTiming.DRAW_FOLLOW_UP,
    )
    private val outcome = RuleDecisionWinOutcome(
        outcomeId = "test:special_win",
        winnerPlayerIds = setOf(winner.id),
        responsiblePlayerIds = setOf(payer.id),
        winningTileId = Uuid.random(),
        revealsWinnerHands = true,
    )

    /** 直接成立的和牌與分數變動一起寫入對局，並關閉選擇流程。 */
    @Test
    fun `a closing win is recorded on the game`() {
        val advanced = RuleDecisionWindows.advance(
            game = game.copy(pendingRuleDecision = decision),
            decision = decision,
            resolution = winningResolution(nextStep = null),
            module = module,
            resolverRegistry = RuleDecisionResolverRegistry(),
            sortsHand = { false },
            ids = IdSource.RANDOM,
        )

        assertEquals(outcome, advanced.ruleDecisionWin)
        assertNull(advanced.pendingRuleDecision)
        assertEquals(winner.score + SCORE, advanced.tableState.players.first { it.id == winner.id }.score)
    }

    /** 一般流局結算前的選擇直接成立和牌時，同一筆寫入移除排定的一般流局結算，由結束本局的流程接手。 */
    @Test
    fun `a win before the exhaustive draw settlement replaces the scheduled settlement`() {
        val beforeDraw = PendingRuleDecision.open(step = decision.step, timing = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)

        val advanced = RuleDecisionWindows.advance(
            game = game.copy(pendingRuleDecision = beforeDraw, pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
            decision = beforeDraw,
            resolution = winningResolution(nextStep = null),
            module = module,
            resolverRegistry = RuleDecisionResolverRegistry(),
            sortsHand = { false },
            ids = IdSource.RANDOM,
        )

        assertNull(advanced.pendingTransition)
        assertNull(advanced.pendingRuleDecision)
        assertEquals(outcome, advanced.ruleDecisionWin)
    }

    /** 結算前的選擇沒有結束本局時，排定的一般流局結算保留到視窗關閉後接續。 */
    @Test
    fun `a choice that keeps the round keeps the scheduled settlement`() {
        val beforeDraw = PendingRuleDecision.open(step = decision.step, timing = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)

        val advanced = RuleDecisionWindows.advance(
            game = game.copy(pendingRuleDecision = beforeDraw, pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
            decision = beforeDraw,
            resolution = RuleDecisionResolution(game.tableState, nextStep = null),
            module = module,
            resolverRegistry = RuleDecisionResolverRegistry(),
            sortsHand = { false },
            ids = IdSource.RANDOM,
        )

        assertEquals(PendingGameTransition.SettleExhaustiveDraw, advanced.pendingTransition)
        assertNull(advanced.pendingRuleDecision)
    }

    /** 排定一般流局結算時，選擇已結束本局卻仍要求下一步，結束本局的流程無法接手，應以契約錯誤拒絕。 */
    @Test
    fun `a choice that ends the round before the draw settlement cannot ask for another step`() {
        val beforeDraw = PendingRuleDecision.open(step = decision.step, timing = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)
        val nextStep = RuleDecisionStep(
            stepId = "test:next",
            stepIndex = 1,
            inputSpecsByPlayerId = mapOf(winner.id to RuleDecisionInputSpec.Confirmation),
            timeSource = RuleDecisionTimeSource.ACTION_TIME,
        )
        val endedRound = game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))))

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = game.copy(pendingRuleDecision = beforeDraw, pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
                decision = beforeDraw,
                resolution = RuleDecisionResolution(endedRound, nextStep = nextStep),
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /** 和牌成立後仍要求下一個選擇步驟時，結束本局的流程無法接手，應以契約錯誤拒絕。 */
    @Test
    fun `a win that keeps the decision open is rejected`() {
        val nextStep = RuleDecisionStep(stepId = "test:next", stepIndex = 1, inputSpecsByPlayerId = mapOf(winner.id to RuleDecisionInputSpec.Confirmation))

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = game.copy(pendingRuleDecision = decision),
                decision = decision,
                resolution = winningResolution(nextStep = nextStep),
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /** 回報的分數增減與實際寫入桌況的不一致時，應以契約錯誤拒絕。 */
    @Test
    fun `a win whose score deltas disagree with the table is rejected`() {
        val resolution = winningResolution(nextStep = null).let { resolution ->
            resolution.copy(win = resolution.win?.copy(scoreDeltas = mapOf(winner.id to 0, payer.id to 0)))
        }

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = game.copy(pendingRuleDecision = decision),
                decision = decision,
                resolution = resolution,
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /** 規則回報和牌成立，但回傳的桌況不是以這些贏家結束本局時，應以契約錯誤拒絕。 */
    @Test
    fun `a win whose table does not end the round with the winners is rejected`() {
        val base = winningResolution(nextStep = null)
        listOf(
            TurnPhase.AwaitingAction,
            TurnPhase.RoundOver(RoundConclusion.Win(setOf(payer.id))),
        ).forEach { phase ->
            assertFailsWith<RuleContractViolationException>("$phase") {
                RuleDecisionWindows.advance(
                    game = game.copy(pendingRuleDecision = decision),
                    decision = decision,
                    resolution = base.copy(tableState = base.tableState.copy(turnPhase = phase)),
                    module = module,
                    resolverRegistry = RuleDecisionResolverRegistry(),
                    sortsHand = { false },
                    ids = IdSource.RANDOM,
                )
            }
        }
    }

    /** 贏家沒有記錄和牌動作時，結束本局的流程找不到贏家，應以契約錯誤拒絕。 */
    @Test
    fun `a win without the winner's win action is rejected`() {
        val resolution = winningResolution(nextStep = null).let { resolution ->
            resolution.copy(
                tableState = resolution.tableState.copy(
                    players = resolution.tableState.players.map { player ->
                        if (player.id == winner.id) player.copy(actionHistory = emptyList()) else player
                    },
                ),
            )
        }

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = game.copy(pendingRuleDecision = decision),
                decision = decision,
                resolution = resolution,
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /** 處理過程中玩家整理手牌時，只有啟用自動理牌的玩家依規則牌序整理權威手牌。 */
    @Test
    fun `sorted hands follow each player's auto sort preference`() {
        val unordered = listOf(Tile.Numeric(Tile.Suit.Dot, 9), Tile.Numeric(Tile.Suit.Dot, 1), Tile.Numeric(Tile.Suit.Dot, 5))
        val tableState = game.tableState.copy(
            players = game.tableState.players.map { player -> player.copy(hand = Hand(tiles = unordered.map { FakeIdentifiedTileFactory.create(it) })) },
        )
        val resolution = RuleDecisionResolution(
            tableState = tableState,
            nextStep = null,
            steps = listOf(TableStep(tableState, listOf(TableStepEvent.HandsSorted(setOf(winner.id, payer.id))))),
        )

        val advanced = RuleDecisionWindows.advance(
            game = game.copy(pendingRuleDecision = decision),
            decision = decision,
            resolution = resolution,
            module = module,
            resolverRegistry = RuleDecisionResolverRegistry(),
            sortsHand = { it == winner.id },
            ids = IdSource.RANDOM,
        )

        val hands = advanced.tableState.players.associate { player -> player.id to player.hand.tiles.map { it.tile } }
        assertEquals(unordered.sortedBy { it.value }, hands.getValue(winner.id))
        assertEquals(unordered, hands.getValue(payer.id))
    }

    /** 整理手牌只排立牌，摸牌位上的牌留在原處，輪到他行動時仍是剛摸到的牌。 */
    @Test
    fun `sorting hands keeps the drawn tile in its slot`() {
        val standing = listOf(9, 5, 1).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 3))
        val tableState = game.tableState.copy(
            players = game.tableState.players.map { player -> if (player.id == winner.id) player.copy(hand = Hand(tiles = standing, lastDrawn = drawn)) else player },
            turnPhase = TurnPhase.AwaitingAction,
        )
        val resolution = RuleDecisionResolution(
            tableState = tableState,
            nextStep = null,
            steps = listOf(TableStep(tableState, listOf(TableStepEvent.HandsSorted(setOf(winner.id))))),
        )

        val advanced = RuleDecisionWindows.advance(
            game = game.copy(pendingRuleDecision = decision),
            decision = decision,
            resolution = resolution,
            module = module,
            resolverRegistry = RuleDecisionResolverRegistry(),
            sortsHand = { true },
            ids = IdSource.RANDOM,
        )
        val presented = RuleDecisionWindows.presentedSteps(resolution, module, sortsHand = { true }).single()

        listOf(advanced.tableState, presented.tableState).forEach { state ->
            val hand = state.players.first { it.id == winner.id }.hand
            assertEquals(standing.reversed(), hand.tiles)
            assertEquals(drawn, hand.lastDrawn)
        }
    }

    /** 呈現的步驟從帶有整理手牌的那一步起，啟用自動理牌的玩家手牌依規則牌序整理，之前的步驟維持原樣。 */
    @Test
    fun `presented steps sort hands from the step that sorts them`() {
        val unordered = listOf(Tile.Numeric(Tile.Suit.Dot, 9), Tile.Numeric(Tile.Suit.Dot, 1), Tile.Numeric(Tile.Suit.Dot, 5))
        val tableState = game.tableState.copy(
            players = game.tableState.players.map { player -> player.copy(hand = Hand(tiles = unordered.map { FakeIdentifiedTileFactory.create(it) })) },
        )
        val resolution = RuleDecisionResolution(
            tableState = tableState,
            nextStep = null,
            steps = listOf(
                TableStep(tableState, emptyList()),
                TableStep(tableState, listOf(TableStepEvent.HandsSorted(setOf(winner.id, payer.id)))),
                TableStep(tableState, emptyList()),
            ),
        )

        val presented = RuleDecisionWindows.presentedSteps(resolution, module, sortsHand = { it == winner.id })

        fun TableStep.hand(playerId: Uuid) = this.tableState.players.first { it.id == playerId }.hand.tiles.map { it.tile }
        assertEquals(listOf(unordered, unordered.sortedBy { it.value }, unordered.sortedBy { it.value }), presented.map { it.hand(winner.id) })
        assertEquals(List(3) { unordered }, presented.map { it.hand(payer.id) })
        assertEquals(resolution.steps.map { it.events }, presented.map { it.events })
    }

    /** 沒有排定流程時，選擇結束本局卻仍要求下一步同樣拒絕：本局結束與新的視窗不在同一筆寫入。 */
    @Test
    fun `a choice that ends the round cannot ask for another step`() {
        val endedRound = game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))))

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = game.copy(pendingRuleDecision = decision),
                decision = decision,
                resolution = RuleDecisionResolution(endedRound, nextStep = nextStep),
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /** 本局結算後的選擇必須保留同一局與同一個結束方式；保留時照常關閉。 */
    @Test
    fun `a round end choice keeps the round and how it concluded`() {
        val roundEnd = PendingRuleDecision.open(step = decision.step, timing = RuleDecisionTiming.ROUND_END)
        val over = game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))))
        val waiting = game.copy(tableState = over, pendingRuleDecision = roundEnd, pendingTransition = PendingGameTransition.AdvanceRound)
        val advance = { resolved: TableState ->
            RuleDecisionWindows.advance(
                game = waiting,
                decision = roundEnd,
                resolution = RuleDecisionResolution(resolved, nextStep = null),
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }

        assertNull(advance(over).pendingRuleDecision)
        assertFailsWith<RuleContractViolationException> { advance(over.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(payer.id))))) }
        assertFailsWith<RuleContractViolationException> { advance(over.copy(roundSerial = over.roundSerial + 1)) }
        assertFailsWith<RuleContractViolationException> { advance(over.copy(turnPhase = TurnPhase.AwaitingAction)) }
    }

    /** 已排定收尾、換局或回房的流程時，選擇不能讓尚未結束的本局結束。 */
    @Test
    fun `a choice under a scheduled transition cannot end the round`() {
        val pending = game.copy(pendingRuleDecision = decision, pendingTransition = PendingGameTransition.BeginRoundEndDecision(1L))
        val endedRound = game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))))

        assertFailsWith<RuleContractViolationException> {
            RuleDecisionWindows.advance(
                game = pending,
                decision = decision,
                resolution = RuleDecisionResolution(endedRound, nextStep = null),
                module = module,
                resolverRegistry = RuleDecisionResolverRegistry(),
                sortsHand = { false },
                ids = IdSource.RANDOM,
            )
        }
    }

    /**
     * 建立贏家收 [SCORE]、責任玩家付 [SCORE] 並記錄贏家自摸的規則結果。
     *
     * @param nextStep 結果要求的下一個選擇步驟。
     * @return 直接成立和牌的規則結果。
     */
    private fun winningResolution(nextStep: RuleDecisionStep?) = RuleDecisionResolution(
        tableState = game.tableState.copy(
            players = game.tableState.players.map { player ->
                when (player.id) {
                    winner.id -> player.copy(score = player.score + SCORE).recordAction(GameAction.Tsumo)
                    payer.id -> player.copy(score = player.score - SCORE)
                    else -> player
                }
            },
            turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))),
        ),
        nextStep = nextStep,
        win = RuleDecisionWin(
            outcome = outcome,
            scoreDeltas = mapOf(winner.id to SCORE, payer.id to -SCORE),
            extensionDetail = null,
        ),
    )

    /** 需要贏家確認的下一個選擇步驟。 */
    private val nextStep = RuleDecisionStep(
        stepId = "test:next",
        stepIndex = 1,
        inputSpecsByPlayerId = mapOf(winner.id to RuleDecisionInputSpec.Confirmation),
        timeSource = RuleDecisionTimeSource.ACTION_TIME,
    )

    /** 測試常數。 */
    private companion object {
        /** 和牌的付款點數。 */
        const val SCORE = 8
    }
}
