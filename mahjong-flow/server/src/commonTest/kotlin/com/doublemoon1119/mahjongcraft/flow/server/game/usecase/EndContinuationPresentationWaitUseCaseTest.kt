package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.savedBase
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [EndContinuationPresentationWaitUseCase] 只移除同一局同一次續打等待的測試。 */
class EndContinuationPresentationWaitUseCaseTest {
    /** 測試用倉庫。 */
    private val repository = FakeGameRepository()

    /** 可推進的測試時間。 */
    private val clock = MutableMonotonicClock()

    /** 決策計時器。 */
    private val timerManager = GameDecisionTimerManager(
        gameRepository = repository,
        authorityResolver = GameDecisionAuthorityResolver(),
        timerFactory = PlayerDecisionTimerFactory(clock),
        clock = clock,
    )

    /** 受測用例。 */
    private val useCase = EndContinuationPresentationWaitUseCase(
        gameRepository = repository,
        timerManager = timerManager,
    )

    /** 移除讀到的那一次等待，開著的續打選擇與桌況不變。 */
    @Test
    fun `the wait read is removed without touching the window or the table`() = runTest {
        val waiting = waitingGame()
        repository.setGame(waiting)

        assertTrue(useCase(waiting, WAIT, repository.loadGeneration()))

        assertEquals(waiting.copy(pendingTransition = null), repository.getGame(waiting.id)?.copy(decisionRevision = waiting.decisionRevision))
    }

    /** 對局已換成另一次等待、另一局或另一場，或已移除時不改變對局。 */
    @Test
    fun `a replaced wait or round is left alone`() = runTest {
        val waiting = waitingGame()
        val replacements = listOf(
            waiting.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = WAIT.instance + 1)),
            waiting.copy(tableState = waiting.tableState.copy(roundSerial = waiting.tableState.roundSerial + 1)),
            waiting.copy(openingGeneration = waiting.openingGeneration + 1),
            waiting.copy(matchId = Uuid.random()),
        )
        replacements.forEach { replaced ->
            repository.setGame(replaced)

            assertFalse(useCase(waiting, WAIT, repository.loadGeneration()))
            assertEquals(replaced, repository.getGame(waiting.id))
        }
        repository.removeTableState(waiting.id)
        assertFalse(useCase(waiting, WAIT, repository.loadGeneration()))
    }

    /** 讀到等待之後權威狀態以同樣內容重新載入：重現的相同等待不移除，保存的基本思考時間也不淘汰。 */
    @Test
    fun `a wait reappearing after a reload is left alone`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        val waiting = turn.copy(
            pendingTransition = WAIT,
            decisionRevision = WAIT.instance,
            interruptedBaseByPlayerId = mapOf(playerId to savedBase(turn, playerId, 3.seconds)),
        )
        repository.setGame(waiting)
        val readGeneration = repository.loadGeneration()
        repository.reload()

        assertFalse(useCase(waiting, WAIT, readGeneration))
        assertEquals(waiting, repository.getGame(waiting.id))
    }

    /** 淘汰計時之後、移除等待之前權威狀態以同樣內容重新載入：移除的交易也拒絕舊的代數，重現的等待留給之後的恢復。 */
    @Test
    fun `a wait reloaded between retirement and removal is left for recovery`() = runTest {
        val waiting = waitingGame()
        val writes = FakeGameRepository().apply { setGame(waiting) }
        var writeCount = 0
        val reloading = object : GameRepository by writes {
            override suspend fun <T> updateGame(
                gameId: Uuid,
                history: (Game?, Game?, T) -> List<HistoryEventDraft>,
                afterReleased: (Game?, T) -> (() -> Unit)?,
                held: VenueWriteProof?,
                block: suspend (Game?) -> Pair<Game?, T>,
            ): T {
                // 第二筆寫入就是移除等待，進入交易前重新載入。
                if (++writeCount == 2) writes.reload()
                return writes.updateGame(gameId = gameId, history = history, afterReleased = afterReleased, held = held, block = block)
            }
        }
        val timers = GameDecisionTimerManager(
            gameRepository = reloading,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val readGeneration = writes.loadGeneration()

        assertFalse(EndContinuationPresentationWaitUseCase(reloading, timers)(waiting, WAIT, readGeneration))
        assertEquals(2, writeCount)
        assertEquals(WAIT, writes.getGame(waiting.id)?.pendingTransition)
    }

    /**
     * 和牌前開始的計時器在等待期間沒有任何校正、到移除時已過期：移除不讓它逾時代打；之後同一位玩家拿到同一種決策時，
     * 重新取得完整的基本思考時間。
     */
    @Test
    fun `a timer started before the wait never times out the decision after it`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        repository.setGame(turn)
        val before = timerManager.reconcile(turn.id).getValue(playerId)
        val waiting = turn.copy(pendingTransition = WAIT, decisionRevision = WAIT.instance)
        repository.setGame(waiting)
        clock.now += 1.hours

        assertTrue(useCase(waiting, WAIT, repository.loadGeneration()))

        assertTrue(timerManager.claimTimedOutDecisions(onClaimed = { _, _ -> }).isEmpty())
        assertEquals(emptySet(), repository.getGame(turn.id)?.forcedAutoPlayPlayerIds)
        val after = timerManager.reconcile(turn.id).getValue(playerId)
        assertEquals(before.phase, after.phase)
        assertEquals(before.time.baseRemaining, after.time.baseRemaining)
        assertFalse(after.time.isTimedOut)
        assertTrue(timerManager.claimTimedOutDecisions(onClaimed = { _, _ -> }).isEmpty())
    }

    /** 對局已不再掛著讀到的那一次等待時，不改變對局，也不動計時器與保存的基本思考時間。 */
    @Test
    fun `a stale request leaves the current timers alone`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        repository.setGame(turn)
        val running = timerManager.reconcile(turn.id)
        val saved = turn.copy(interruptedBaseByPlayerId = mapOf(playerId to savedBase(turn, playerId, 3.seconds)))
        val replacements = listOf(
            saved,
            saved.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = WAIT.instance + 1), decisionRevision = WAIT.instance + 1),
            saved.copy(tableState = saved.tableState.copy(roundSerial = saved.tableState.roundSerial + 1), pendingTransition = WAIT, decisionRevision = WAIT.instance),
        )
        replacements.forEach { replaced ->
            repository.setGame(replaced)

            assertFalse(useCase(turn.copy(pendingTransition = WAIT, decisionRevision = WAIT.instance), WAIT, repository.loadGeneration()))

            assertEquals(replaced, repository.getGame(turn.id))
            assertEquals(running, timerManager.getStatuses(turn.id))
        }
    }

    /** 等待之前中斷時保存的基本思考時間不帶到等待之後，同一位玩家的同一種決策取得完整的基本思考時間。 */
    @Test
    fun `base time saved before the wait is not carried past it`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        repository.setGame(turn)
        val full = timerManager.reconcile(turn.id).getValue(playerId).time.baseRemaining
        timerManager.clearAll()
        val waiting = turn.copy(pendingTransition = WAIT, decisionRevision = WAIT.instance, interruptedBaseByPlayerId = mapOf(playerId to savedBase(turn, playerId, 1.seconds)))
        repository.setGame(waiting)

        assertTrue(useCase(waiting, WAIT, repository.loadGeneration()))

        assertEquals(emptyMap(), repository.getGame(turn.id)?.interruptedBaseByPlayerId)
        assertEquals(full, timerManager.reconcile(turn.id).getValue(playerId).time.baseRemaining)
    }

    /**
     * 等待期間停止伺服器時，只寫回保留思考時間：不保存基本思考時間，到期也不進入強制自動操作。重新啟動、移除等待後，
     * 同一位玩家的同一種決策取得完整的基本思考時間。
     */
    @Test
    fun `stopping the server during the wait keeps no earlier decision time`() = runTest {
        listOf(1.seconds, 1.hours).forEach { elapsed ->
            val playerId = Uuid.random()
            val turn = turnGame(playerId)
            repository.setGame(turn)
            val full = timerManager.reconcile(turn.id).getValue(playerId).time.baseRemaining
            val waiting = turn.copy(pendingTransition = WAIT, decisionRevision = WAIT.instance)
            repository.setGame(waiting)
            clock.now += elapsed

            timerManager.settleAll()

            val saved = assertNotNull(repository.getGame(turn.id))
            assertEquals(emptyMap(), saved.interruptedBaseByPlayerId, "after $elapsed")
            assertEquals(emptySet(), saved.forcedAutoPlayPlayerIds, "after $elapsed")
            assertTrue(useCase(saved, WAIT, repository.loadGeneration()))
            assertEquals(full, timerManager.reconcile(turn.id).getValue(playerId).time.baseRemaining, "after $elapsed")
            timerManager.clearAll()
        }
    }

    /**
     * 只有一位玩家、剛摸牌輪到自己打牌的對局。
     *
     * @param playerId 玩家。
     * @return 對局。
     */
    private fun turnGame(playerId: Uuid): Game = Game(
        tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 等待續打的和牌呈現、開著續打選擇的對局。
     *
     * @return 對局。
     */
    private fun waitingGame(): Game = Game(
        tableState = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig()),
        flowConfig = GameFlowConfig(),
        matchSeed = testMatchSeed(0),
        pendingTransition = WAIT,
        pendingRuleDecision = PendingRuleDecision.open(
            step = RuleDecisionStep(stepId = "test:continue", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
            timing = RuleDecisionTiming.WIN_CONTINUES,
        ),
        decisionRevision = WAIT.instance,
    )

    private companion object {
        /** 測試用的等待。 */
        val WAIT = PendingGameTransition.AwaitContinuationPresentation(instance = 4L)
    }
}

/** 可由測試直接推進的單調時間來源。 */
private class MutableMonotonicClock : MonotonicClock {
    /** 目前回傳的單調時間。 */
    var now: Duration = Duration.ZERO

    /** 回傳目前測試指定的單調時間。 */
    override fun now(): Duration = now
}
