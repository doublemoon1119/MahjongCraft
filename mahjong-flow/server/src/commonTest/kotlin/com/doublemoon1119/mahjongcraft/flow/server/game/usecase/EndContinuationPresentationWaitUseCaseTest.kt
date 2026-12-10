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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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

    /** 淘汰計時與移除等待兩筆寫入讀到同一次等待，也都在讀到它的那一次載入。 */
    @Test
    fun `both writes check the same wait in the same load`() = runTest {
        val waiting = savedWaitingGame(turnGame(Uuid.random()))
        val writes = FakeGameRepository().apply { setGame(waiting) }
        val intercepted = InterceptedWrites(writes) { _, write -> write() }.apply { startCounting() }

        assertTrue(intercepted.useCase(clock)(waiting, WAIT, writes.loadGeneration()))

        assertEquals(listOf<Pair<PendingGameTransition?, Long>>(WAIT to writes.loadGeneration(), WAIT to writes.loadGeneration()), intercepted.reads)
    }

    /** 淘汰計時之後、移除等待之前，同一次載入中換成另一次等待：移除的交易也核對等待本身，不移除新的等待。 */
    @Test
    fun `a wait replaced between retirement and removal is left alone`() = runTest {
        val waiting = savedWaitingGame(turnGame(Uuid.random()))
        val writes = FakeGameRepository().apply { setGame(waiting) }
        val next = PendingGameTransition.AwaitContinuationPresentation(instance = WAIT.instance + 1)
        var replaced: Game? = null
        val intercepted = InterceptedWrites(writes) { index, write ->
            if (index == REMOVAL) {
                val other = checkNotNull(writes.getGame(waiting.id)).copy(pendingTransition = next, decisionRevision = next.instance)
                replaced = other
                writes.setGame(other)
            }
            write()
        }.apply { startCounting() }

        assertFalse(intercepted.useCase(clock)(waiting, WAIT, writes.loadGeneration()))

        assertEquals(listOf<Pair<PendingGameTransition?, Long>>(WAIT to writes.loadGeneration(), next to writes.loadGeneration()), intercepted.reads)
        assertEquals(assertNotNull(replaced), writes.getGame(waiting.id))
    }

    /** 淘汰計時的寫入採用之前被取消：等待、保存的基本思考時間與計時器都不變。 */
    @Test
    fun `a cancellation before the retirement is adopted keeps the wait and the timers`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        val writes = FakeGameRepository().apply { setGame(turn) }
        val intercepted = InterceptedWrites(writes) { index, write -> if (index == RETIREMENT) throw CancellationException("cancelled before retirement") else write() }
        val timers = intercepted.timers(clock)
        val running = timers.reconcile(turn.id)
        val waiting = savedWaitingGame(turn)
        writes.setGame(waiting)
        intercepted.startCounting()

        assertFailsWith<CancellationException> { EndContinuationPresentationWaitUseCase(intercepted, timers)(waiting, WAIT, writes.loadGeneration()) }

        assertEquals(waiting, writes.getGame(waiting.id))
        assertEquals(running, timers.getStatuses(waiting.id))
    }

    /** 淘汰計時的寫入採用之後才出現看得到的失敗：計時器照回執換下，保存的基本思考時間已淘汰，等待留給之後的恢復。 */
    @Test
    fun `a failure after the retirement is adopted retires the timers and leaves the wait`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        val writes = FakeGameRepository().apply { setGame(turn) }
        val intercepted = InterceptedWrites(writes) { index, write ->
            write()
            if (index == RETIREMENT) throw IllegalStateException("failed after retirement")
        }
        val timers = intercepted.timers(clock)
        timers.reconcile(turn.id)
        val waiting = savedWaitingGame(turn)
        writes.setGame(waiting)
        intercepted.startCounting()

        assertFailsWith<IllegalStateException> { EndContinuationPresentationWaitUseCase(intercepted, timers)(waiting, WAIT, writes.loadGeneration()) }

        val retired = assertNotNull(writes.getGame(waiting.id))
        assertEquals(WAIT, retired.pendingTransition)
        assertEquals(emptyMap(), retired.interruptedBaseByPlayerId)
        assertEquals(emptyMap(), timers.getStatuses(waiting.id))
        assertEquals(1, intercepted.reads.size)
    }

    /** 移除等待的寫入採用之前被取消：計時已淘汰，等待仍在，留給之後的恢復。 */
    @Test
    fun `a cancellation before the removal leaves retired timing and the wait`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        val writes = FakeGameRepository().apply { setGame(turn) }
        val intercepted = InterceptedWrites(writes) { index, write -> if (index == REMOVAL) throw CancellationException("cancelled before removal") else write() }
        val timers = intercepted.timers(clock)
        timers.reconcile(turn.id)
        val waiting = savedWaitingGame(turn)
        writes.setGame(waiting)
        intercepted.startCounting()

        assertFailsWith<CancellationException> { EndContinuationPresentationWaitUseCase(intercepted, timers)(waiting, WAIT, writes.loadGeneration()) }

        val retired = assertNotNull(writes.getGame(waiting.id))
        assertEquals(WAIT, retired.pendingTransition)
        assertEquals(emptyMap(), retired.interruptedBaseByPlayerId)
        assertEquals(emptyMap(), timers.getStatuses(waiting.id))
    }

    /**
     * 移除等待的寫入採用之後才出現看得到的失敗：等待已移除，失敗時已沒有計時器與保存的基本思考時間；
     * 即使和牌前的計時器已用掉一段時間，之後的校正也重新給完整的基本思考時間。
     */
    @Test
    fun `a failure after the removal is adopted leaves no wait and ordinary timing`() = runTest {
        val playerId = Uuid.random()
        val turn = turnGame(playerId)
        val writes = FakeGameRepository().apply { setGame(turn) }
        val intercepted = InterceptedWrites(writes) { index, write ->
            write()
            if (index == REMOVAL) throw IllegalStateException("failed after removal")
        }
        val timers = intercepted.timers(clock)
        val full = timers.reconcile(turn.id).getValue(playerId).time.baseRemaining
        val waiting = savedWaitingGame(turn)
        writes.setGame(waiting)
        intercepted.startCounting()
        clock.now += 1.seconds

        assertFailsWith<IllegalStateException> { EndContinuationPresentationWaitUseCase(intercepted, timers)(waiting, WAIT, writes.loadGeneration()) }

        val ended = assertNotNull(writes.getGame(waiting.id))
        assertNull(ended.pendingTransition)
        assertEquals(emptyMap(), ended.interruptedBaseByPlayerId)
        assertEquals(emptyMap(), timers.getStatuses(waiting.id))
        assertEquals(full, timers.reconcile(waiting.id).getValue(playerId).time.baseRemaining)
    }

    /**
     * 等待續打、等待之前中斷時保存了基本思考時間的對局。
     *
     * @param turn 輪到唯一的玩家打牌的對局，見 [turnGame]。
     * @return 同一場地的對局。
     */
    private fun savedWaitingGame(turn: Game): Game {
        val playerId = turn.tableState.players.single().id
        return turn.copy(
            pendingTransition = WAIT,
            decisionRevision = WAIT.instance,
            interruptedBaseByPlayerId = mapOf(playerId to savedBase(turn, playerId, 3.seconds)),
        )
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

        /** 淘汰計時的寫入次序。 */
        const val RETIREMENT = 1

        /** 移除等待的寫入次序。 */
        const val REMOVAL = 2
    }
}

/** 可由測試直接推進的單調時間來源。 */
private class MutableMonotonicClock : MonotonicClock {
    /** 目前回傳的單調時間。 */
    var now: Duration = Duration.ZERO

    /** 回傳目前測試指定的單調時間。 */
    override fun now(): Duration = now
}

/**
 * 開始計數後，依寫入的先後次序介入 [writes] 的 [GameRepository.updateGame]，並記下每筆寫入讀到的待完成流程與載入代數。
 *
 * @property writes 實際保存對局的倉庫。
 * @property around 以寫入次序（從 1 起算）與實際寫入的動作決定這筆寫入怎麼進行，例如不寫入就取消，或寫入後丟出失敗。
 */
private class InterceptedWrites(
    private val writes: FakeGameRepository,
    private val around: suspend (index: Int, write: suspend () -> Unit) -> Unit,
) : GameRepository by writes {
    /** 已開始計數時為 true。開始之前的寫入照常進行，不介入也不記錄。 */
    private var counting = false

    /** 開始計數後已開始的寫入筆數。 */
    private var count = 0

    /** 每筆實際進入交易的寫入讀到的待完成流程與載入代數。 */
    val reads = mutableListOf<Pair<PendingGameTransition?, Long>>()

    /** 從下一筆寫入開始計數與介入，讓準備階段的寫入（例如建立計時器）不算在受測的寫入裡。 */
    fun startCounting() {
        counting = true
    }

    override suspend fun <T> updateGame(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        held: VenueWriteProof?,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): T {
        if (!counting) return writes.updateGame(gameId = gameId, history = history, afterReleased = afterReleased, held = held, block = block)
        var result: Result<T>? = null
        around(++count) {
            result = Result.success(
                value = writes.updateGame(gameId = gameId, history = history, afterReleased = afterReleased, held = held) { game ->
                    reads += game?.pendingTransition to writes.loadGeneration()
                    block(game)
                },
            )
        }
        return checkNotNull(result) { "The write was skipped without a failure" }.getOrThrow()
    }

    /**
     * 經過這個倉庫寫入的決策計時器。
     *
     * @param clock 時間來源。
     * @return 決策計時器。
     */
    fun timers(clock: MonotonicClock): GameDecisionTimerManager = GameDecisionTimerManager(
        gameRepository = this,
        authorityResolver = GameDecisionAuthorityResolver(),
        timerFactory = PlayerDecisionTimerFactory(clock),
        clock = clock,
    )

    /**
     * 經過這個倉庫寫入的受測用例。
     *
     * @param clock 時間來源。
     * @return 受測用例。
     */
    fun useCase(clock: MonotonicClock): EndContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(this, timers(clock))
}
