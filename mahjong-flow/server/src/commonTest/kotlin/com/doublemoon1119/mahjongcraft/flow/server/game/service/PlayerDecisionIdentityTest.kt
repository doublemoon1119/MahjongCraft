package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證 [playerDecisionIdentity] 只在玩家要做的決策改變時改變。 */
class PlayerDecisionIdentityTest {
    /** 無狀態的操作權解析器。 */
    private val resolver = PlayerActionContextResolver()

    /**
     * 自己回合以決策修訂區分：
     *
     * - 修訂改變時不同。
     * - 只有計時改變時相同。
     * - 場次、局序或開局世代不同時不同。
     */
    @Test
    fun `an own turn is identified by the decision revision`() {
        val currentId = Uuid.random()
        val game = gameOf(
            tableState = FakeTableStateFactory.create(
                players = listOf(
                    FakeMahjongPlayerFactory.create(id = currentId, hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.East))),
                    FakeMahjongPlayerFactory.create(),
                ),
            ),
        ).copy(decisionRevision = 4L)
        val identity = assertNotNull(game.playerDecisionIdentity(currentId, resolver))

        assertEquals(PlayerDecisionPhase.OWN_TURN, identity.phase)
        assertEquals(4L, identity.ownTurnRevision)
        assertNull(identity.occasionId)
        assertEquals(identity, game.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId + (currentId to 3.seconds)).playerDecisionIdentity(currentId, resolver))
        val changed = listOf(
            game.copy(decisionRevision = 5L),
            game.copy(matchId = Uuid.random()),
            game.copy(tableState = game.tableState.copy(roundSerial = game.tableState.roundSerial + 1)),
            game.copy(openingGeneration = 1L),
        )
        changed.forEach { other -> assertNotEquals(illegal = identity, actual = other.playerDecisionIdentity(currentId, resolver), message = "$other") }
    }

    /**
     * 回應別人的打牌以那一次回應機會區分：
     *
     * - 其他玩家先回應、決策修訂改變時相同。
     * - 另一次回應機會不同。
     * - 自己已回應之後不再在等他。
     */
    @Test
    fun `a discard reaction is identified by its occasion`() {
        val waitingId = Uuid.random()
        val otherId = Uuid.random()
        val reaction = PendingReaction(
            discarderId = Uuid.random(),
            tileId = Uuid.random(),
            eligiblePlayerIds = linkedSetOf(waitingId, otherId),
            responses = emptyMap(),
            ronPlayerIds = linkedSetOf(waitingId, otherId),
            id = Uuid.random(),
        )
        val players = listOf(waitingId, otherId).map { FakeMahjongPlayerFactory.create(id = it) }
        val game = gameOf(tableState = FakeTableStateFactory.create(players = players, pendingReaction = reaction))
        val identity = assertNotNull(game.playerDecisionIdentity(waitingId, resolver))

        assertEquals(PlayerDecisionPhase.DISCARD_REACTION, identity.phase)
        assertEquals(reaction.id, identity.occasionId)
        assertNull(identity.ownTurnRevision)
        val othersAnswered = game.copy(
            tableState = game.tableState.copy(turnPhase = TurnPhase.AwaitingDiscardReaction(reaction.copy(responses = mapOf(otherId to GameAction.Pass)))),
            decisionRevision = 9L,
        )
        assertEquals(identity, othersAnswered.playerDecisionIdentity(waitingId, resolver))
        val nextOccasion = game.copy(tableState = game.tableState.copy(turnPhase = TurnPhase.AwaitingDiscardReaction(reaction.copy(id = Uuid.random()))))
        assertNotEquals(illegal = identity, actual = nextOccasion.playerDecisionIdentity(waitingId, resolver))
        val answered = game.copy(tableState = game.tableState.copy(turnPhase = TurnPhase.AwaitingDiscardReaction(reaction.copy(responses = mapOf(waitingId to GameAction.Pass)))))
        assertNull(answered.playerDecisionIdentity(waitingId, resolver))
    }

    /**
     * 規則選擇以選擇視窗區分：
     *
     * - 其他參與者先提交時相同。
     * - 下一個視窗（例如同一規則的下一步）不同。
     * - 自己已提交之後不再在等他。
     */
    @Test
    fun `a rule decision is identified by its window`() {
        val waitingId = Uuid.random()
        val otherId = Uuid.random()
        val step = RuleDecisionStep(
            stepId = "mahjongcraft:test_step",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(waitingId to RuleDecisionInputSpec.Confirmation, otherId to RuleDecisionInputSpec.Confirmation),
        )
        val window = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.entries.first(), step = step)
        val table = FakeTableStateFactory.create(players = listOf(waitingId, otherId).map { FakeMahjongPlayerFactory.create(id = it) })
        val game = gameOf(table, window)
        val identity = assertNotNull(game.playerDecisionIdentity(waitingId, resolver))

        assertEquals(PlayerDecisionPhase.RULE_DECISION, identity.phase)
        assertEquals(window.id, identity.occasionId)
        val othersSubmitted = game.copy(
            pendingRuleDecision = window.copy(submissionsByPlayerId = mapOf(otherId to RuleDecisionSubmission.Confirmed)),
            decisionRevision = 3L,
        )
        assertEquals(identity, othersSubmitted.playerDecisionIdentity(waitingId, resolver))
        assertNotEquals(illegal = identity, actual = game.copy(pendingRuleDecision = window.copy(id = Uuid.random())).playerDecisionIdentity(waitingId, resolver))
        val submitted = game.copy(pendingRuleDecision = window.copy(submissionsByPlayerId = mapOf(waitingId to RuleDecisionSubmission.Confirmed)))
        assertNull(submitted.playerDecisionIdentity(waitingId, resolver))
    }

    /**
     * 規則選擇開著或流程暫停時，不退回底下的桌況：
     *
     * - 已提交或不參與規則選擇的玩家，即使底下輪到他打牌，也沒有在等他。
     * - 掛著待完成流程、等待續打的和牌呈現，或對局已結束時，沒有在等任何人。
     */
    @Test
    fun `an open rule decision or a paused flow hides the turn underneath`() {
        val currentId = Uuid.random()
        val otherId = Uuid.random()
        val table = FakeTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(id = currentId, hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.East))),
                FakeMahjongPlayerFactory.create(id = otherId),
            ),
        )
        val ownTurn = gameOf(table)
        assertEquals(PlayerDecisionPhase.OWN_TURN, ownTurn.playerDecisionIdentity(currentId, resolver)?.phase)
        val step = RuleDecisionStep(
            stepId = "mahjongcraft:test_step",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(currentId to RuleDecisionInputSpec.Confirmation, otherId to RuleDecisionInputSpec.Confirmation),
            timeSource = RuleDecisionTimeSource.ACTION_TIME,
        )
        val window = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.entries.first(), step = step)
        val othersOnly = step.copy(inputSpecsByPlayerId = mapOf(otherId to RuleDecisionInputSpec.Confirmation))
        val hidden = listOf(
            ownTurn.copy(pendingRuleDecision = window.copy(submissionsByPlayerId = mapOf(currentId to RuleDecisionSubmission.Confirmed))),
            ownTurn.copy(pendingRuleDecision = window.copy(step = othersOnly)),
            ownTurn.copy(pendingTransition = PendingGameTransition.AdvanceRound),
            ownTurn.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L), pendingRuleDecision = window),
            ownTurn.copy(isMatchOver = true),
        )

        hidden.forEach { game -> assertNull(game.playerDecisionIdentity(currentId, resolver), "game: $game") }
        assertEquals(PlayerDecisionPhase.RULE_ACTION, ownTurn.copy(pendingRuleDecision = window).playerDecisionIdentity(currentId, resolver)?.phase)
    }

    /**
     * 建立只帶指定桌況與規則選擇的對局。
     *
     * @param tableState 對局的桌況。
     * @param pendingRuleDecision 進行中的規則選擇。沒有時為 null。
     * @return 測試用的對局。
     */
    private fun gameOf(tableState: TableState, pendingRuleDecision: PendingRuleDecision? = null): Game = Game(
        tableState = tableState,
        flowConfig = GameFlowConfig(),
        pendingRuleDecision = pendingRuleDecision,
    )
}
