package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [CommandWriteGuard] 在交易內判斷玩家命令的寫入，與共用的接受條件 [acceptsPlayerCommand] 的測試。 */
class CommandWriteGuardTest {
    /** 測試用倉庫。 */
    private val repository = FakeGameRepository()

    /** 規則選擇開著或掛著待完成流程時只接受規則選擇的提交；等待續打的和牌呈現時一律不接受。 */
    @Test
    fun `the acceptance condition depends on the command kind`() {
        val game = inRound()
        val wait = game.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))

        assertTrue(acceptsPlayerCommand(game, ruleSubmission = false))
        assertFalse(acceptsPlayerCommand(game.copy(pendingRuleDecision = window()), ruleSubmission = false))
        assertTrue(acceptsPlayerCommand(game.copy(pendingRuleDecision = window()), ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(game.copy(pendingTransition = PendingGameTransition.AdvanceRound), ruleSubmission = false))
        assertTrue(acceptsPlayerCommand(game.copy(pendingTransition = PendingGameTransition.AdvanceRound), ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(wait, ruleSubmission = true))
        assertFalse(acceptsPlayerCommand(wait.copy(pendingRuleDecision = window()), ruleSubmission = true))
    }

    /** 第一筆寫入讀到不接受命令的對局時拒絕，對局不變；接受時照常寫入。 */
    @Test
    fun `the first write must find a game that accepts the command`() = runTest {
        val open = inRound().copy(pendingRuleDecision = window())
        repository.setGame(open)

        assertEquals(GuardedCommandResult.Rejected, runGuardedCommand(open.id, ruleSubmission = false) { touch(open.id) })
        assertEquals(open, repository.getGame(open.id))
        assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(open.id, ruleSubmission = true) { touch(open.id) })
    }

    /** 之後的寫入可以接著命令自己開啟的選擇，但不能落在等待續打的和牌呈現上。 */
    @Test
    fun `later writes may follow the command's own window but never a continuation wait`() = runTest {
        val game = inRound()
        repository.setGame(game)

        val chained = runGuardedCommand(game.id, ruleSubmission = false) {
            repository.updateGame(game.id) { it!!.copy(pendingRuleDecision = window()) to Unit }
            touch(game.id)
        }
        assertEquals(GuardedCommandResult.Completed(Unit), chained)

        repository.setGame(game)
        val waiting = game.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        val interrupted = runGuardedCommand(game.id, ruleSubmission = false) {
            touch(game.id)
            repository.setGame(waiting)
            touch(game.id)
        }
        assertEquals(GuardedCommandResult.Rejected, interrupted)
        assertEquals(waiting, repository.getGame(game.id))
    }

    /** 命令攔下拒絕的例外照常返回時，結果仍是拒絕，之後的寫入也一律拒絕。 */
    @Test
    fun `a rejection stays even when the command swallows it`() = runTest {
        val waiting = inRound().copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        repository.setGame(waiting)

        val result = runGuardedCommand(waiting.id, ruleSubmission = true) {
            runCatching { touch(waiting.id) }
            repository.setGame(waiting.copy(pendingTransition = null))
            runCatching { touch(waiting.id) }
        }

        assertEquals(GuardedCommandResult.Rejected, result)
        assertEquals(waiting.copy(pendingTransition = null), repository.getGame(waiting.id))
    }

    /** 守門只限制同一場地的寫入。 */
    @Test
    fun `writes to another venue are not guarded`() = runTest {
        val waiting = inRound().copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        repository.setGame(waiting)
        val other = inRound()
        repository.setGame(other)

        assertEquals(GuardedCommandResult.Completed(Unit), runGuardedCommand(other.id, ruleSubmission = false) { touch(waiting.id) })
    }

    /**
     * 對 [gameId] 寫入一筆不影響流程的改變。
     *
     * @param gameId 場地。
     */
    private suspend fun touch(gameId: Uuid) {
        repository.updateGame(gameId) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
    }

    /**
     * 本局進行中的對局。
     *
     * @return 對局。
     */
    private fun inRound(): Game = Game(
        tableState = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 不需要任何人輸入的規則選擇。
     *
     * @return 規則選擇。
     */
    private fun window(): PendingRuleDecision = PendingRuleDecision.open(
        step = RuleDecisionStep(stepId = "test:window", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
        timing = RuleDecisionTiming.WIN_CONTINUES,
    )
}
