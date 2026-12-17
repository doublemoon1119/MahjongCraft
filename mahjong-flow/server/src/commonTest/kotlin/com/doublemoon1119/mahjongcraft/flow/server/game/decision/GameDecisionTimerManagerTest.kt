package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueUnavailableHeldException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [GameDecisionTimerManager] 的決策保留與剩餘思考時間結算測試。 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameDecisionTimerManagerTest {
    /** 一位玩家回應之後，他的計時器結算保留思考時間；另一位還在等的玩家沿用原本的計時器。 */
    @Test
    fun `a reaction keeps the other player's timer`() = runTest {
        val fixtures = Fixtures()
        val firstId = Uuid.random()
        val secondId = Uuid.random()
        val game = fixtures.reactionGame(firstId, secondId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds
        fixtures.repository.updateGame(game.id) { current ->
            val pending = current!!.tableState.pendingReaction!!
            current.copy(
                tableState = current.tableState.copy(
                    turnPhase = TurnPhase.AwaitingDiscardReaction(pending.copy(responses = mapOf(firstId to GameAction.Pass))),
                ),
            ) to Unit
        }

        val statuses = fixtures.manager.reconcile(game.id)

        assertEquals(setOf(secondId), statuses.keys)
        assertEquals(PlayerDecisionPhase.DISCARD_REACTION, statuses.getValue(secondId).phase)
        assertEquals(0.milliseconds, statuses.getValue(secondId).time.baseRemaining)
        assertEquals(17_000.milliseconds, statuses.getValue(secondId).time.reserveRemaining)
        val updatedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(17_000.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(firstId))
        assertEquals(20_000.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(secondId))
    }

    /** 同一場地換成另一場後，舊場的計時器不延續到新場，也不把舊場用掉的保留思考時間寫進新場。 */
    @Test
    fun `a timer of the previous match is not carried into the next match`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds
        val replacement = game.copy(matchId = Uuid.random())
        fixtures.repository.setGame(replacement)

        val statuses = fixtures.manager.reconcile(game.id)

        assertEquals(20_000.milliseconds, statuses.getValue(playerId).time.reserveRemaining)
        assertEquals(replacement.remainingReserveByPlayerId, fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId)
    }

    /** 同一場地換成另一場後暫停，不把舊場計時器的剩餘時間寫進新場。 */
    @Test
    fun `pausing after a new match keeps the previous match timer out`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 2_000.milliseconds
        val replacement = game.copy(matchId = Uuid.random())
        fixtures.repository.setGame(replacement)

        fixtures.manager.pause(game.id)

        val current = fixtures.repository.getGame(game.id)!!
        assertEquals(replacement.interruptedBaseByPlayerId, current.interruptedBaseByPlayerId)
        assertEquals(replacement.remainingReserveByPlayerId, current.remainingReserveByPlayerId)
    }

    /**
     * 移除對局的寫入一被權威儲存採用，那一場的計時器就移除，不寫回；沒有改變對局的寫入與其他場地的計時器不受影響。
     */
    @Test
    fun `an adopted removal retires the timers of the departed match only`() = runTest {
        val (repository, fixtures) = storeBacked()
        val game = fixtures.reactionGame(Uuid.random())
        val other = fixtures.reactionGame(Uuid.random())
        repository.updateGame(game.id) { game to Unit }
        repository.updateGame(other.id) { other to Unit }
        fixtures.manager.reconcile(game.id)
        fixtures.manager.reconcile(other.id)
        val running = fixtures.manager.samples.value
        val otherWritten = repository.getGame(other.id)
        fixtures.clock.now = 8_000.milliseconds

        repository.updateGame(game.id) { current -> current to Unit }

        assertSame(running, fixtures.manager.samples.value)

        repository.updateGame(game.id) { null to Unit }

        assertEquals(emptyMap(), fixtures.manager.samples.value.timersOf(game.id))
        assertEquals(running.timersOf(other.id), fixtures.manager.samples.value.timersOf(other.id))
        assertEquals(otherWritten, repository.getGame(other.id))
    }

    /** 場地換成另一場的寫入一被權威儲存採用，舊場的計時器就移除；之後的校正為新的一場重新計時。 */
    @Test
    fun `an adopted replacement retires the timers of the previous match`() = runTest {
        val (repository, fixtures) = storeBacked()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        repository.updateGame(game.id) { game to Unit }
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds
        val replacement = repository.getGame(game.id)!!.copy(matchId = Uuid.random())

        repository.updateGame(game.id) { replacement to Unit }

        assertEquals(emptyMap(), fixtures.manager.getStatuses(game.id))
        assertTrue(game.id in fixtures.manager.samples.value.removedVersions)
        assertEquals(replacement.remainingReserveByPlayerId, repository.getGame(game.id)!!.remainingReserveByPlayerId)
        assertEquals(20_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.reserveRemaining)
    }

    /** 一筆權威交易同時移除一個場地的對局、換掉另一個場地的對局時，交易採用後兩者的計時器都已移除，未改變的場地照舊。 */
    @Test
    fun `one transaction retiring several venues removes all their timers`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val fixtures = Fixtures(gameRepository = repository)
        val removed = fixtures.reactionGame(Uuid.random())
        val replaced = fixtures.reactionGame(Uuid.random())
        val untouched = fixtures.reactionGame(Uuid.random())
        listOf(removed, replaced, untouched).forEach { game ->
            repository.updateGame(game.id) { game to Unit }
            fixtures.manager.reconcile(game.id)
        }
        val untouchedTimers = fixtures.manager.samples.value.timersOf(untouched.id)

        store.update { state ->
            val replacement = state.games.getValue(replaced.id).copy(matchId = Uuid.random())
            AuthoritativeStateUpdate(state.copy(games = state.games - removed.id + (replaced.id to replacement)), Unit)
        }

        val sample = fixtures.manager.samples.value
        assertEquals(emptyMap(), sample.timersOf(removed.id))
        assertEquals(emptyMap(), sample.timersOf(replaced.id))
        assertEquals(untouchedTimers, sample.timersOf(untouched.id))
    }

    /**
     * 以真實的權威儲存建立管理器，對局的離開經提交通知交給管理器。
     *
     * @return 倉庫與共用它的測試設定。
     */
    private fun storeBacked(): Pair<GameRepository, Fixtures> {
        val repository = componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
        return repository to Fixtures(gameRepository = repository)
    }

    /** 驗證失去決策權的 timer 會結算保留思考時間 並從 runtime 索引移除。 */
    @Test
    fun `test removed decision settles reserve time`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds
        fixtures.repository.updateGame(game.id) { current ->
            current!!.copy(tableState = current.tableState.copy(turnPhase = TurnPhase.AwaitingDraw)) to Unit
        }

        val statuses = fixtures.manager.reconcile(game.id)

        assertTrue(statuses.isEmpty())
        assertEquals(
            expected = 17_000.milliseconds,
            actual = fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId),
        )
    }

    /** 同一位玩家換到另一種決策時重新取得基本思考時間，保留已扣除的保留思考時間。 */
    @Test
    fun `a player gets fresh base time for the next kind of decision`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds
        fixtures.repository.updateGame(game.id) { current ->
            val currentPlayer = current!!.tableState.currentPlayer
            current.copy(
                tableState = current.tableState.copy(
                    turnPhase = TurnPhase.AwaitingDiscard,
                    players = current.tableState.players.map { player ->
                        if (player.id == playerId) {
                            player.copy(actionHistory = currentPlayer.actionHistory + GameAction.Pon(Uuid.random(), emptyList()))
                        } else {
                            player
                        }
                    },
                ),
            ) to Unit
        }

        val status = fixtures.manager.reconcile(game.id).getValue(playerId)

        assertEquals(PlayerDecisionPhase.OWN_TURN, status.phase)
        assertEquals(5_000.milliseconds, status.time.baseRemaining)
        assertEquals(17_000.milliseconds, status.time.reserveRemaining)
        assertEquals(
            expected = 17_000.milliseconds,
            actual = fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId),
        )
    }

    /**
     * 同一種決策換成另一個時，即使中間沒有校正看到空檔，也結算舊計時器並給新的決策完整基本思考時間；之後的校正沿用新的計時器。
     * 自己回合的決策依據改變、下一次回應機會都是。
     */
    @Test
    fun `the next decision of the same kind gets full base time`() = runTest {
        val cases = listOf<Pair<String, (Fixtures, Uuid) -> Game>>(
            "own turn" to { fixtures, playerId -> fixtures.ownTurnGame(playerId) },
            "reaction" to { fixtures, playerId -> fixtures.reactionGame(playerId) },
        )
        cases.forEach { (name, create) ->
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            val game = create(fixtures, playerId)
            fixtures.repository.setGame(game)
            val phase = fixtures.manager.reconcile(game.id).getValue(playerId).phase
            fixtures.clock.now = 7_000.milliseconds
            fixtures.changeDecision(game.id)

            val next = fixtures.manager.reconcile(game.id).getValue(playerId)

            assertEquals(phase, next.phase, name)
            assertEquals(5_000.milliseconds, next.time.baseRemaining, name)
            assertEquals(18_000.milliseconds, next.time.reserveRemaining, name)
            assertEquals(18_000.milliseconds, fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId), name)

            fixtures.clock.now = 8_000.milliseconds
            assertEquals(4_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining, name)
        }
    }

    /** 已採用的寫入沒有換掉玩家的決策時，計時器繼續，不重新給基本思考時間。 */
    @Test
    fun `a write that keeps the decision keeps the timer`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 3_000.milliseconds
        fixtures.repository.updateGame(game.id) { current -> current!!.copy(offlinePauseElapsed = 1.seconds) to Unit }

        val status = fixtures.manager.reconcile(game.id).getValue(playerId)

        assertEquals(2_000.milliseconds, status.time.baseRemaining)
        assertEquals(20_000.milliseconds, status.time.reserveRemaining)
    }

    /** 沿用中的計時器已涵蓋同一個決策，這個決策另有的保存在校正時移除，之後不會再被接續。 */
    @Test
    fun `a kept timer drops the saved base time of its decision`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.repository.setGame(game.withInterruptedBase(playerId, 1.seconds))
        fixtures.clock.now = 3_000.milliseconds

        assertEquals(2_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining)

        assertEquals(emptyMap(), fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId)
    }

    /** 決策換掉後才到期的計時器不認領逾時，也不讓玩家進入強制自動操作；之後的校正結算它，替目前的決策重新計時。 */
    @Test
    fun `a timer of a replaced decision is never claimed`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.changeDecision(game.id)
        val changed = fixtures.repository.peekGame(game.id)
        fixtures.clock.now = 26_000.milliseconds

        val claimed = fixtures.claim()

        assertEquals(emptyList(), claimed)
        assertEquals(emptyList(), fixtures.delivered)
        assertEquals(changed, fixtures.repository.peekGame(game.id))
        assertTrue(fixtures.manager.getStatuses(game.id).getValue(playerId).time.isTimedOut)

        val next = fixtures.manager.reconcile(game.id).getValue(playerId)

        assertEquals(5_000.milliseconds, next.time.baseRemaining)
        assertEquals(0.milliseconds, next.time.reserveRemaining)
        assertEquals(emptySet(), fixtures.repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)
    }

    /**
     * 一場的結算卡住時，那一場在時限後取消並列為未結算，其他場照常結算。
     *
     * - 配合取消的場在寬限內結束。
     * - 不配合取消的場在寬限後被放下，結算照樣返回。
     */
    @Test
    fun `a stuck venue is left unsettled and the others still settle`() = runTest {
        listOf(true, false).forEach { cooperative ->
            val fixtures = Fixtures()
            val games = List(2) { fixtures.ownTurnGame(Uuid.random()) }
            games.forEach { game ->
                fixtures.repository.setGame(game)
                fixtures.manager.reconcile(game.id)
            }
            val never = CompletableDeferred<Unit>()
            var stuck: Uuid? = null
            fixtures.repository.beforeWrite = {
                fixtures.repository.beforeWrite = null
                stuck = fixtures.manager.venueIds().first()
                if (cooperative) awaitCancellation() else withContext(NonCancellable) { never.await() }
            }

            val unsettled = fixtures.manager.settleAll()

            val settled = games.single { it.id != unsettled.single() }
            assertEquals(setOf(checkNotNull(stuck)), unsettled, "cooperative: $cooperative")
            assertTrue(fixtures.repository.getGame(settled.id)!!.interruptedBaseByPlayerId.isNotEmpty(), "cooperative: $cooperative")
            assertTrue(fixtures.repository.getGame(unsettled.single())!!.interruptedBaseByPlayerId.isEmpty(), "cooperative: $cooperative")
            never.complete(Unit)
        }
    }

    /** 逾時的場在取消寬限內才完成結算時仍列為未結算。 */
    @Test
    fun `a venue that finishes during the cancellation grace stays unsettled`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.ownTurnGame(Uuid.random())
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.repository.beforeWrite = { withContext(NonCancellable) { delay(1_200.milliseconds) } }

        val unsettled = fixtures.manager.settleAll(perVenueTimeout = 1.seconds, cancellationGrace = 500.milliseconds)

        assertEquals(setOf(game.id), unsettled)
        assertTrue(fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId.isNotEmpty(), "The late settlement still committed")
    }

    /** 一場的結算丟錯時那一場列為未結算，其他場照常結算，全部嘗試完才丟出錯誤。 */
    @Test
    fun `a failing venue does not stop the others from settling`() = runTest {
        val fixtures = Fixtures()
        val games = List(2) { fixtures.ownTurnGame(Uuid.random()) }
        games.forEach { game ->
            fixtures.repository.setGame(game)
            fixtures.manager.reconcile(game.id)
        }
        var writes = 0
        fixtures.repository.beforeWrite = { if (writes++ == 0) throw IllegalStateException("settle failed") }

        assertFailsWith<IllegalStateException> { fixtures.manager.settleAll() }

        assertEquals(1, games.count { fixtures.repository.getGame(it.id)!!.interruptedBaseByPlayerId.isNotEmpty() })
    }

    /** 驗證結算計時後重建管理器，會接續已保存的基本思考時間，而非重新給滿。不執行平台存檔或重啟。 */
    @Test
    fun `test session restart resumes interrupted base time instead of granting a fresh one`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 1_500.milliseconds

        fixtures.manager.settleAll()

        val settledGame = fixtures.repository.getGame(game.id)!!
        assertEquals(savedBase(game, playerId, 3_500.milliseconds), settledGame.interruptedBaseByPlayerId.getValue(playerId))
        assertEquals(20_000.milliseconds, settledGame.remainingReserveByPlayerId.getValue(playerId))
        assertTrue(settledGame.forcedAutoPlayPlayerIds.isEmpty())

        // 比照全新 session：共用同一 repository 與 clock，但是全新的 manager 實例，不繼承任何既有 runtime timer。
        val status = fixtures.restartedManager().reconcile(game.id).getValue(playerId)

        assertEquals(3_500.milliseconds, status.time.baseRemaining)
        assertEquals(20_000.milliseconds, status.time.reserveRemaining)
        assertTrue(
            actual = fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId.isEmpty(),
            message = "the interrupted base time must be consumed once resumed, not left around for reuse",
        )
    }

    /** 驗證已耗盡全部思考時間的決策在 settle 時不會留下可接續的基本思考時間，而是直接進入強制自動操作。 */
    @Test
    fun `test settle all does not resume a fully timed out decision`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.repository.setGame(game.withInterruptedBase(playerId, 1.seconds))
        fixtures.clock.now = 26_000.milliseconds

        fixtures.manager.settleAll()

        val settledGame = fixtures.repository.getGame(game.id)!!
        assertTrue(settledGame.interruptedBaseByPlayerId.isEmpty())
        assertEquals(0.milliseconds, settledGame.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(setOf(playerId), settledGame.forcedAutoPlayPlayerIds)
    }

    /**
     * 停機時已逾時、但已失去計時資格的玩家不進入強制自動操作，只寫回保留思考時間；他同一個決策既有的保存留著，決策換掉的玩家也一樣
     * 不進入強制自動操作。
     */
    @Test
    fun `settling a timed out timer without its decision does not force auto play`() = runTest {
        val fixtures = Fixtures()
        val aiId = Uuid.random()
        val changedId = Uuid.random()
        val game = fixtures.reactionGame(aiId)
        val other = fixtures.ownTurnGame(changedId)
        fixtures.repository.setGame(game)
        fixtures.repository.setGame(other)
        fixtures.manager.reconcile(game.id)
        fixtures.manager.reconcile(other.id)
        val saved = savedBase(game, aiId, 2.seconds)
        fixtures.repository.setGame(game.copy(aiPlayerStrategyKeys = mapOf(aiId to "test:ai"), interruptedBaseByPlayerId = mapOf(aiId to saved)))
        fixtures.changeDecision(other.id)
        fixtures.clock.now = 26_000.milliseconds

        fixtures.manager.settleAll()

        val ai = fixtures.repository.getGame(game.id)!!
        assertEquals(emptySet(), ai.forcedAutoPlayPlayerIds)
        assertEquals(0.milliseconds, ai.remainingReserveByPlayerId.getValue(aiId))
        // 仍是同一個決策，只是由 AI 決定：保存耗盡後的基本思考時間，不進入強制自動操作。
        assertEquals(mapOf(aiId to saved.copy(base = 0.milliseconds)), ai.interruptedBaseByPlayerId)
        val changed = fixtures.repository.getGame(other.id)!!
        assertEquals(emptySet(), changed.forcedAutoPlayPlayerIds)
        assertEquals(0.milliseconds, changed.remainingReserveByPlayerId.getValue(changedId))
        assertEquals(emptyMap(), changed.interruptedBaseByPlayerId)
        assertEquals(emptyMap(), fixtures.manager.getAllStatuses())
    }

    /** 等待續打的和牌呈現時停機只寫回保留思考時間：已逾時也不進入強制自動操作，保存的基本思考時間也清除。 */
    @Test
    fun `settling during a continuation wait only writes the reserve`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        val waiting = game.withInterruptedBase(playerId, 1.seconds).copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        fixtures.repository.setGame(waiting)
        fixtures.clock.now = 26_000.milliseconds

        fixtures.manager.settleAll()

        val settled = fixtures.repository.getGame(game.id)!!
        assertEquals(emptySet(), settled.forcedAutoPlayPlayerIds)
        assertEquals(emptyMap(), settled.interruptedBaseByPlayerId)
        assertEquals(0.milliseconds, settled.remainingReserveByPlayerId.getValue(playerId))
    }

    /** 驗證中斷基本思考時間只接續一次：重建後再次退出重進不會重複套用同一筆中斷資料。 */
    @Test
    fun `test resumed base time is not reused across multiple restarts`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 1_500.milliseconds
        fixtures.manager.settleAll()

        val firstRestart = fixtures.restartedManager()
        firstRestart.reconcile(game.id)
        fixtures.clock.now = 2_500.milliseconds
        firstRestart.settleAll()

        val reSettledGame = fixtures.repository.getGame(game.id)!!
        // 第一次重連後已接續過一次（剩 3_500ms），這次又過 1_000ms，應留 2_500ms、不是回到原始 3_500ms。
        assertEquals(2_500.milliseconds, reSettledGame.interruptedBaseByPlayerId.getValue(playerId).base)

        val status = fixtures.restartedManager().reconcile(game.id).getValue(playerId)

        assertEquals(2_500.milliseconds, status.time.baseRemaining)
    }

    /** 驗證 session 停止時一次結算所有有效 timer 並清除 runtime 狀態。 */
    @Test
    fun `test settle all persists every active reserve and clears timers`() = runTest {
        val fixtures = Fixtures()
        val firstId = Uuid.random()
        val secondId = Uuid.random()
        val game = fixtures.reactionGame(firstId, secondId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 8_000.milliseconds

        fixtures.manager.settleAll()

        val updatedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(17_000.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(firstId))
        assertEquals(17_000.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(secondId))
        assertTrue(fixtures.manager.getStatuses(game.id).isEmpty())
    }

    /** 驗證完整逾時只會被取得一次並交出一次，並持久標記玩家進入強制自動操作。 */
    @Test
    fun `test timed out decision activates forced auto play once`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 25_000.milliseconds

        val claimed = fixtures.claim()

        val expected = listOf(TimedOutPlayerDecision(game.id, game.matchId, playerId, PlayerDecisionPhase.DISCARD_REACTION))
        assertEquals(expected, claimed)
        assertEquals(listOf(game.id to expected), fixtures.delivered)
        val updatedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(0.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(setOf(playerId), updatedGame.forcedAutoPlayPlayerIds)
        assertTrue(fixtures.claim().isEmpty())
        assertEquals(1, fixtures.delivered.size)
    }

    /** 某一場的認領被採用之後，之後的場次失敗時，這一場的認領已交出；重試只交出失敗的那一場，不再認領已交出的場次。 */
    @Test
    fun `a claimed match is delivered even when a later match fails`() = runTest {
        val fixtures = Fixtures()
        val firstId = Uuid.random()
        val secondId = Uuid.random()
        val first = fixtures.reactionGame(firstId)
        val second = fixtures.reactionGame(secondId)
        fixtures.repository.setGame(first)
        fixtures.repository.setGame(second)
        fixtures.manager.reconcile(first.id)
        fixtures.manager.reconcile(second.id)
        fixtures.clock.now = 26_000.milliseconds
        var writes = 0
        fixtures.repository.beforeWrite = { if (++writes == 2) throw IllegalStateException("second match failed") }

        assertEquals("second match failed", assertFailsWith<IllegalStateException> { fixtures.claim() }.message)

        val firstClaim = listOf(TimedOutPlayerDecision(first.id, first.matchId, firstId, PlayerDecisionPhase.DISCARD_REACTION))
        assertEquals(listOf(first.id to firstClaim), fixtures.delivered)
        assertEquals(setOf(firstId), fixtures.repository.getGame(first.id)!!.forcedAutoPlayPlayerIds)
        assertEquals(emptySet(), fixtures.repository.getGame(second.id)!!.forcedAutoPlayPlayerIds)

        fixtures.repository.beforeWrite = null
        val retried = fixtures.claim()

        val secondClaim = listOf(TimedOutPlayerDecision(second.id, second.matchId, secondId, PlayerDecisionPhase.DISCARD_REACTION))
        assertEquals(secondClaim, retried)
        assertEquals(listOf(first.id to firstClaim, second.id to secondClaim), fixtures.delivered)
        assertEquals(0.milliseconds, fixtures.repository.getGame(first.id)!!.remainingReserveByPlayerId.getValue(firstId))
    }

    /** 場地已沒有對局時，移除這一場已逾時的計時器，不交出任何認領；還沒逾時的計時器留著。 */
    @Test
    fun `timed out timers of a removed game are dropped without a claim`() = runTest {
        val fixtures = Fixtures()
        val firstId = Uuid.random()
        val secondId = Uuid.random()
        val reaction = fixtures.reactionGame(firstId, secondId)
        val game = reaction.copy(remainingReserveByPlayerId = reaction.remainingReserveByPlayerId + (secondId to 60.seconds))
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.repository.removeGame(game.id)
        fixtures.clock.now = 30_000.milliseconds

        assertEquals(emptyList(), fixtures.claim())

        assertEquals(emptyList(), fixtures.delivered)
        assertEquals(setOf(secondId), fixtures.manager.getStatuses(game.id).keys)
    }

    /**
     * 驗證等待續打的和牌呈現時，逾時不被認領，也不改變對局；校正會移除計時器。等待移除後的校正重新給完整時間，不沿用等待前的計時。
     */
    @Test
    fun `a continuation wait neither times out nor carries the earlier timer`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ruleDecisionGame(playerId)
        val base = game.flowConfig.ruleDecision!!.base
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        val waiting = game.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        fixtures.repository.setGame(waiting)
        fixtures.clock.now = base + 1_000.milliseconds

        assertTrue(fixtures.claim().isEmpty())
        assertEquals(waiting, fixtures.repository.getGame(game.id))
        fixtures.manager.reconcile(game.id)
        assertTrue(fixtures.manager.getStatuses(game.id).isEmpty())

        fixtures.repository.setGame(game.copy(remainingReserveByPlayerId = fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId))
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now += base - 1_000.milliseconds
        assertTrue(fixtures.claim().isEmpty())
        fixtures.clock.now += 2_000.milliseconds
        assertEquals(
            expected = listOf(TimedOutPlayerDecision(game.id, game.matchId, playerId, PlayerDecisionPhase.RULE_DECISION)),
            actual = fixtures.claim(),
        )
    }

    /**
     * 驗證 [PlayerDecisionPhase.RULE_DECISION] 逾時進入強制自動操作時，不會清空玩家的共用保留
     * 思考時間池——這個階段從未動用過那個池子，逾時只代表規則選擇時間用完，跟其他階段
     * 逾時會把保留思考時間歸零的行為不同。
     */
    @Test
    fun `test rule decision timeout does not clear reserve pool`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ruleDecisionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = game.flowConfig.ruleDecision!!.base + 1_000.milliseconds

        val claimed = fixtures.claim()

        assertEquals(
            expected = listOf(TimedOutPlayerDecision(game.id, game.matchId, playerId, PlayerDecisionPhase.RULE_DECISION)),
            actual = claimed,
        )
        val updatedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(20_000.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(setOf(playerId), updatedGame.forcedAutoPlayPlayerIds)
    }

    /** 比照一般動作計時的規則選擇逾時時，會用完共用保留時間並進入強制自動操作。 */
    @Test
    fun `test rule action timeout clears reserve pool`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ruleDecisionGame(playerId, RuleDecisionTimeSource.ACTION_TIME)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 31_000.milliseconds

        val claimed = fixtures.claim()

        assertEquals(
            expected = listOf(TimedOutPlayerDecision(game.id, game.matchId, playerId, PlayerDecisionPhase.RULE_ACTION)),
            actual = claimed,
        )
        val updatedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(0.milliseconds, updatedGame.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(setOf(playerId), updatedGame.forcedAutoPlayPlayerIds)
    }

    /** 驗證離開規則選擇階段時，不把此階段未使用的保留時間零值寫回玩家共用時間池。 */
    @Test
    fun `test leaving rule decision does not overwrite reserve pool`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ruleDecisionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 5_000.milliseconds
        fixtures.repository.updateGame(game.id) { current ->
            current!!.copy(pendingRuleDecision = null) to Unit
        }

        val statuses = fixtures.manager.reconcile(game.id)

        assertTrue(statuses.isEmpty())
        assertEquals(
            expected = 20_000.milliseconds,
            actual = fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId),
        )
    }

    /** 驗證暫停會保存剩餘時間，且暫停期間經過的單調時間不會被計入決策時間。 */
    @Test
    fun `test pause preserves remaining time until decision resumes`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 1_500.milliseconds

        fixtures.manager.pause(game.id)

        assertTrue(fixtures.manager.getStatuses(game.id).isEmpty())
        val pausedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(savedBase(game, playerId, 3_500.milliseconds), pausedGame.interruptedBaseByPlayerId.getValue(playerId))
        assertEquals(20_000.milliseconds, pausedGame.remainingReserveByPlayerId.getValue(playerId))

        fixtures.clock.now = 11_500.milliseconds
        val resumed = fixtures.manager.reconcile(game.id).getValue(playerId)
        assertEquals(3_500.milliseconds, resumed.time.baseRemaining)
        assertEquals(20_000.milliseconds, resumed.time.reserveRemaining)
        assertEquals(emptyMap(), fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId)

        fixtures.clock.now = 12_500.milliseconds
        assertEquals(2_500.milliseconds, fixtures.manager.getStatuses(game.id).getValue(playerId).time.baseRemaining)
    }

    /** 暫停時決策已換掉的玩家不保存基本思考時間，只寫回保留思考時間；下一個決策取得完整基本思考時間。 */
    @Test
    fun `pausing a replaced decision saves no base time`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.changeDecision(game.id)
        fixtures.clock.now = 7_000.milliseconds

        fixtures.manager.pause(game.id)

        val paused = fixtures.repository.getGame(game.id)!!
        assertEquals(emptyMap(), paused.interruptedBaseByPlayerId)
        assertEquals(18_000.milliseconds, paused.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(5_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining)
    }

    /** 暫停之後決策換掉時，保存的基本思考時間不接續，在下一次校正清除；新的決策取得完整基本思考時間。 */
    @Test
    fun `base time saved for a replaced decision is dropped`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 1_500.milliseconds
        fixtures.manager.pause(game.id)
        fixtures.changeDecision(game.id)

        val resumed = fixtures.manager.reconcile(game.id).getValue(playerId)

        assertEquals(5_000.milliseconds, resumed.time.baseRemaining)
        assertEquals(emptyMap(), fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId)
    }

    /**
     * 回應機會期間暫時失去計時資格（進入強制自動操作名單）不清除同一個決策的保存，恢復資格後接續；自己回合進入名單會換掉決策，
     * 保存清除，恢復之後取得完整基本思考時間。
     */
    @Test
    fun `losing eligibility keeps the saved base time only for the same decision`() = runTest {
        val cases = listOf<Triple<String, (Fixtures, Uuid) -> Game, Boolean>>(
            Triple("reaction", { fixtures, playerId -> fixtures.reactionGame(playerId) }, true),
            Triple("own turn", { fixtures, playerId -> fixtures.ownTurnGame(playerId) }, false),
        )
        cases.forEach { (name, create, keepsSaved) ->
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            val game = create(fixtures, playerId)
            fixtures.repository.setGame(game)
            fixtures.manager.reconcile(game.id)
            fixtures.clock.now = 1_500.milliseconds
            fixtures.manager.pause(game.id)
            fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }

            assertEquals(emptyMap(), fixtures.manager.reconcile(game.id), name)
            assertEquals(keepsSaved, fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId.isNotEmpty(), name)

            fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = emptySet()) to Unit }
            fixtures.clock.now = 10_000.milliseconds

            val expected = if (keepsSaved) 3_500.milliseconds else 5_000.milliseconds
            assertEquals(expected, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining, name)
            assertEquals(emptyMap(), fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId, name)
        }
    }

    /**
     * 計時中暫時失去計時資格（例如開啟自動操作）、仍在做同一個決策時結算計時器並保存剩餘基本思考時間；恢復資格時接續一次，
     * 不能靠開關自動操作取回完整的基本思考時間。
     */
    @Test
    fun `a running timer losing eligibility saves its base for the same decision`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 2_000.milliseconds
        fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }

        assertEquals(emptyMap(), fixtures.manager.reconcile(game.id))
        val settled = fixtures.repository.getGame(game.id)!!
        assertEquals(20_000.milliseconds, settled.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(3_000.milliseconds, settled.interruptedBaseByPlayerId.getValue(playerId).base)

        fixtures.clock.now = 30_000.milliseconds
        fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = emptySet()) to Unit }

        assertEquals(3_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining)
        assertEquals(emptyMap(), fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId)
    }

    /** 暫停時玩家暫時失去計時資格、仍在做同一個決策：保存剩餘基本思考時間，恢復資格後接續。 */
    @Test
    fun `pausing saves the base of a temporarily ineligible decision`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 1_000.milliseconds
        fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }

        fixtures.manager.pause(game.id)

        assertEquals(4_000.milliseconds, fixtures.repository.getGame(game.id)!!.interruptedBaseByPlayerId.getValue(playerId).base)
        fixtures.repository.updateGame(game.id) { current -> current!!.copy(forcedAutoPlayPlayerIds = emptySet()) to Unit }
        assertEquals(4_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining)
    }

    /** 驗證規則選擇暫停只保存基本時間，不會覆寫玩家共用的保留思考時間池。 */
    @Test
    fun `test pausing rule decision preserves reserve pool`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ruleDecisionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 5_000.milliseconds

        fixtures.manager.pause(game.id)

        val pausedGame = fixtures.repository.getGame(game.id)!!
        assertEquals(20_000.milliseconds, pausedGame.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(
            expected = game.flowConfig.ruleDecision!!.base - 5_000.milliseconds,
            actual = pausedGame.interruptedBaseByPlayerId.getValue(playerId).base,
        )
    }

    /** 計時器改變時發布新的場地版本，內容相同的校正不發布；場地沒有計時器之後從樣本移除，再有計時器時版本繼續往前。 */
    @Test
    fun `samples publish a new venue version only when the timers change`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        val absentBefore = fixtures.manager.samples.value.keyOf(game.id)

        fixtures.manager.reconcile(game.id)
        val started = fixtures.manager.samples.value
        fixtures.manager.reconcile(game.id)

        assertSame(started, fixtures.manager.samples.value)
        val timer = assertNotNull(started.timersOf(game.id)[playerId])
        assertEquals(playerId, timer.timer.playerId)
        assertEquals(GameDecisionAuthorityResolver().resolve(game)[playerId], timer.decision)

        fixtures.repository.updateGame(game.id) { current -> current!!.copy(matchId = Uuid.random()) to Unit }

        val stopped = fixtures.manager.samples.value
        assertEquals(emptyMap(), stopped.venues)
        assertNotEquals(absentBefore, stopped.keyOf(game.id), "A removal between two absent samples changes the key")
        assertNotEquals(started.keyOf(game.id), stopped.keyOf(game.id))

        fixtures.manager.reconcile(game.id)
        assertTrue(fixtures.manager.samples.value.keyOf(game.id).version > started.keyOf(game.id).version)
    }

    @Test
    fun `removing another venue's timers keeps the key of a venue without timers`() = runTest {
        val fixtures = Fixtures()
        val waiting = fixtures.ownTurnGame(Uuid.random())
        val other = fixtures.ownTurnGame(Uuid.random())
        fixtures.repository.setGame(other)
        val absent = fixtures.manager.samples.value.keyOf(waiting.id)

        fixtures.manager.reconcile(other.id)
        fixtures.repository.updateGame(other.id) { current -> current!!.copy(matchId = Uuid.random()) to Unit }

        assertEquals(absent, fixtures.manager.samples.value.keyOf(waiting.id))
    }

    @Test
    fun `removing the timers of a venue whose game is gone keeps no record of the venue`() = runTest {
        val fixtures = Fixtures()
        val reconciled = fixtures.ownTurnGame(Uuid.random())
        val discarded = fixtures.ownTurnGame(Uuid.random())
        listOf(reconciled, discarded).forEach { game ->
            fixtures.repository.setGame(game)
            fixtures.manager.reconcile(game.id)
        }
        val active = listOf(reconciled, discarded).associate { it.id to fixtures.manager.samples.value.keyOf(it.id) }

        fixtures.repository.removeGame(reconciled.id)
        fixtures.manager.reconcile(reconciled.id)
        fixtures.repository.updateGame(discarded.id) { null to Unit }

        val samples = fixtures.manager.samples.value
        assertEquals(emptyMap(), samples.venues)
        assertEquals(emptyMap(), samples.removedVersions)
        active.forEach { (id, key) -> assertNotEquals(key, samples.keyOf(id)) }
    }

    @Test
    fun `a paused venue whose game is removed elsewhere loses its record on the next sweep`() = runTest {
        val fixtures = Fixtures()
        val removed = fixtures.ownTurnGame(Uuid.random())
        val kept = fixtures.ownTurnGame(Uuid.random())
        listOf(removed, kept).forEach { game ->
            fixtures.repository.setGame(game)
            fixtures.manager.reconcile(game.id)
            fixtures.manager.pause(game.id)
        }
        val paused = fixtures.manager.samples.value
        assertEquals(setOf(removed.id, kept.id), paused.removedVersions.keys)

        fixtures.repository.removeGame(removed.id)
        fixtures.manager.forgetRemovedVenues()

        val swept = fixtures.manager.samples.value
        assertEquals(setOf(kept.id), swept.removedVersions.keys)
        assertEquals(paused.keyOf(kept.id), swept.keyOf(kept.id))
        assertNotEquals(paused.keyOf(removed.id), swept.keyOf(removed.id))
    }

    /** 全部結算以開始時的時間點為準：前一個場地卡住期間經過的時間，不算進後面的場地。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `settling all uses one cutoff even when an earlier venue stalls`() = runTest {
        val fixtures = Fixtures()
        val laterPlayerId = Uuid.random()
        val earlier = fixtures.reactionGame(Uuid.random())
        val later = fixtures.reactionGame(laterPlayerId)
        listOf(earlier, later).forEach { game ->
            fixtures.repository.setGame(game)
            fixtures.manager.reconcile(game.id)
        }
        val stalled = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixtures.repository.beforeWrite = {
            fixtures.repository.beforeWrite = null
            stalled.complete(Unit)
            release.await()
        }
        val settling = launch { fixtures.manager.settleAll() }
        stalled.await()

        fixtures.clock.now = 25_000.milliseconds
        release.complete(Unit)
        settling.join()

        val settled = fixtures.repository.getGame(later.id)!!
        assertEquals(emptySet(), settled.forcedAutoPlayPlayerIds)
        assertEquals(20_000.milliseconds, settled.remainingReserveByPlayerId.getValue(laterPlayerId))
    }

    /** 清掃列出對局之後，同一個場地重新建立對局並再次移除計時器時，新的紀錄保留，不被清掃丟掉。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a sweep keeps a removal recorded after it listed the games`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.ownTurnGame(Uuid.random())
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.manager.pause(game.id)
        fixtures.repository.removeGame(game.id)
        val listed = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixtures.repository.afterGetAllGameIds = {
            fixtures.repository.afterGetAllGameIds = null
            listed.complete(Unit)
            release.await()
        }
        val sweep = launch { fixtures.manager.forgetRemovedVenues() }
        listed.await()

        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.manager.pause(game.id)
        val recreated = fixtures.manager.samples.value.keyOf(game.id)
        release.complete(Unit)
        sweep.join()

        assertEquals(recreated, fixtures.manager.samples.value.keyOf(game.id))
    }

    /** 計時器記下建立時讀到的權威狀態載入代數。 */
    @Test
    fun `a timer carries the load generation it was built from`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.repository.currentLoadGeneration = 5L

        fixtures.manager.reconcile(game.id)

        assertEquals(5L, fixtures.manager.samples.value.timersOf(game.id).getValue(playerId).loadGeneration)
    }

    /** 清除全部計時器時清除世代前進，場地的比較鍵因此一定改變，即使之後又以相同版本號建立計時器。 */
    @Test
    fun `clearing all timers moves every venue to a new key`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        val before = fixtures.manager.samples.value

        fixtures.manager.clearAll()

        val cleared = fixtures.manager.samples.value
        assertEquals(before.clearGeneration + 1, cleared.clearGeneration)
        assertEquals(emptyMap(), cleared.timersOf(game.id))
        assertNotEquals(before.keyOf(game.id), cleared.keyOf(game.id))
    }

    /** 一個場地的計時交易卡住時，另一個場地照常校正與認領逾時。 */
    @Test
    fun `a stuck venue does not hold up the timers of another venue`() = runTest {
        val fixtures = Fixtures()
        val stuck = fixtures.reactionGame(Uuid.random())
        val otherPlayerId = Uuid.random()
        val other = fixtures.reactionGame(otherPlayerId)
        fixtures.repository.setGame(stuck)
        fixtures.repository.setGame(other)
        val gate = CompletableDeferred<Unit>()
        fixtures.repository.beforeWrite = {
            fixtures.repository.beforeWrite = null
            gate.await()
        }
        val blocked = launch { fixtures.manager.reconcile(stuck.id) }
        runCurrent()

        withTimeout(1.seconds) {
            assertEquals(setOf(otherPlayerId), fixtures.manager.reconcile(other.id).keys)
            fixtures.clock.now = 25_000.milliseconds
            assertEquals(listOf(otherPlayerId), fixtures.manager.claimTimedOutDecisions(other.id) { _, _ -> }.map { it.playerId })
        }
        assertTrue(blocked.isActive)
        gate.complete(Unit)
        blocked.join()

        val samples = fixtures.manager.samples.value
        assertEquals(setOf(stuck.id), samples.venues.keys, "The stuck venue still installs its timers")
        assertEquals(setOf(other.id), samples.removedVersions.keys, "The other venue's claim stays published")
    }

    /** 清除全部計時器之前開始、清除之後才完成的校正不換上計時器。 */
    @Test
    fun `a reconcile finishing after clearing all timers installs nothing`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.reactionGame(Uuid.random())
        fixtures.repository.setGame(game)
        val gate = CompletableDeferred<Unit>()
        fixtures.repository.beforeWrite = {
            fixtures.repository.beforeWrite = null
            gate.await()
        }
        val running = launch { fixtures.manager.reconcile(game.id) }
        runCurrent()

        fixtures.manager.clearAll()
        gate.complete(Unit)
        running.join()

        assertEquals(emptyMap(), fixtures.manager.samples.value.timersOf(game.id))
    }

    /** 不需要寫入的校正沒有回執、不換版本，仍換上新的計時器。 */
    @Test
    fun `a reconcile without a write still installs the timers`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        val version = fixtures.repository.getGameVersioned(game.id).version
        var receipts = 0

        val statuses = collectingCommitReceipts(onReceipt = { receipts++ }) { fixtures.manager.reconcile(game.id) }

        assertEquals(0, receipts)
        assertEquals(version, fixtures.repository.getGameVersioned(game.id).version)
        assertEquals(setOf(playerId), statuses.keys)
        assertEquals(statuses, fixtures.manager.getStatuses(game.id))
    }

    /** 建立新計時器時丟錯，對局與原本的計時器都不變。 */
    @Test
    fun `a failure while building the next timer keeps the game and the timers`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.changeDecision(game.id)
        val changed = fixtures.repository.peekGame(game.id)
        fixtures.clock.now = 7_000.milliseconds
        fixtures.clock.failAfterCalls = 1

        assertFailsWith<IllegalStateException> { fixtures.manager.reconcile(game.id) }

        assertEquals(changed, fixtures.repository.peekGame(game.id))
        val running = fixtures.manager.getStatuses(game.id).getValue(playerId).time
        assertEquals(0.milliseconds, running.baseRemaining)
        assertEquals(18_000.milliseconds, running.reserveRemaining)
    }

    /** 場地不可用時淘汰（例如移除續打等待）被拒，對局與計時器不變；暫停照常寫回並移除計時器。 */
    @Test
    fun `retiring at an unavailable venue is rejected while pausing still writes back`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val fixtures = Fixtures(gameRepository = repository)
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        repository.updateGame(game.id) { game to Unit }
        fixtures.manager.reconcile(game.id)
        val written = repository.getGame(game.id)
        val running = fixtures.manager.samples.value
        store.setVenueAvailability { false }
        fixtures.clock.now = 7_000.milliseconds

        assertFailsWith<VenueUnavailableHeldException> { fixtures.manager.retireAll(game.id) { it } }

        assertEquals(written, repository.getGame(game.id))
        assertSame(running, fixtures.manager.samples.value)
        fixtures.manager.pause(game.id)
        assertEquals(emptyMap(), fixtures.manager.samples.value.timersOf(game.id))
        assertEquals(18_000.milliseconds, repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))
    }

    /** 權威儲存要求寫入證明時，暫停、恢復、淘汰、認領逾時與全部結算都經場地寫入提交並改變對局。 */
    @Test
    fun `every timer write commits under enforced venue write proofs`() = runTest {
        fun enforced(): Pair<GameRepository, Fixtures> {
            val repository = componentValidatedGameRepository(AuthoritativeStateStore(enforcesVenueWriteProofs = true), componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
            return repository to Fixtures(gameRepository = repository)
        }

        val (ownTurnRepository, ownTurn) = enforced()
        val playerId = Uuid.random()
        val game = ownTurn.ownTurnGame(playerId)
        ownTurnRepository.updateGame(game.id) { game to Unit }
        ownTurn.manager.reconcile(game.id)
        ownTurn.clock.now = 1_500.milliseconds
        ownTurn.manager.pause(game.id)
        assertEquals(savedBase(game, playerId, 3_500.milliseconds), ownTurnRepository.getGame(game.id)!!.interruptedBaseByPlayerId.getValue(playerId))
        ownTurn.manager.reconcile(game.id)
        assertEquals(emptyMap(), ownTurnRepository.getGame(game.id)!!.interruptedBaseByPlayerId)
        ownTurn.clock.now = 10_000.milliseconds
        assertTrue(ownTurn.manager.retireAll(game.id) { it })
        assertEquals(15_000.milliseconds, ownTurnRepository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))
        ownTurn.manager.reconcile(game.id)
        ownTurn.clock.now = 18_000.milliseconds
        ownTurn.manager.settleAll()
        assertEquals(12_000.milliseconds, ownTurnRepository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))

        val (reactionRepository, reaction) = enforced()
        val reactingId = Uuid.random()
        val reactionGame = reaction.reactionGame(reactingId)
        reactionRepository.updateGame(reactionGame.id) { reactionGame to Unit }
        reaction.manager.reconcile(reactionGame.id)
        reaction.clock.now = 25_000.milliseconds
        assertEquals(listOf(TimedOutPlayerDecision(reactionGame.id, reactionGame.matchId, reactingId, PlayerDecisionPhase.DISCARD_REACTION)), reaction.claim())
        assertEquals(setOf(reactingId), reactionRepository.getGame(reactionGame.id)!!.forcedAutoPlayPlayerIds)
    }

    /** 交易內確認須暫停時照暫停處理：寫回並保存，不建立新的計時器；之後的校正從保存處接續。 */
    @Test
    fun `a reconcile that finds the venue paused inside its write pauses instead`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.clock.now = 2_000.milliseconds

        assertEquals(emptyMap(), fixtures.manager.reconcile(game.id, paused = { it.id == game.id }))

        assertEquals(emptyMap(), fixtures.manager.samples.value.timersOf(game.id))
        assertEquals(3_000.milliseconds, fixtures.repository.peekGame(game.id)!!.interruptedBaseByPlayerId.getValue(playerId).base)
        fixtures.clock.now = 6_000.milliseconds
        assertEquals(3_000.milliseconds, fixtures.manager.reconcile(game.id).getValue(playerId).time.baseRemaining)
    }

    /** 計時作業持有場地的寫入：另一個寫入持有場地時等它放開，放開之後才讀計時器與時間。 */
    @Test
    fun `a timer operation waits for the venue write and samples time after acquiring it`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.reactionGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        val release = CompletableDeferred<Unit>()
        val holding = launch { fixtures.repository.writeVenue(game.id) { release.await() } }
        runCurrent()
        val started = fixtures.manager.samples.value

        val pausing = launch { fixtures.manager.pause(game.id) }
        runCurrent()

        assertSame(started, fixtures.manager.samples.value)
        fixtures.clock.now = 4_000.milliseconds
        release.complete(Unit)
        holding.join()
        pausing.join()

        assertEquals(1_000.milliseconds, fixtures.repository.peekGame(game.id)!!.interruptedBaseByPlayerId.getValue(playerId).base)
    }

    /** 交易在算好新的計時器之後被拒絕時，對局與原本的計時器都不變；之後成功時只結算一次。 */
    @Test
    fun `a rejected write keeps the previous timers`() = runTest {
        var rejecting = false
        val repository = GameRepositoryImpl(AuthoritativeStateStore()) { if (rejecting) throw IllegalArgumentException("rejected") }
        val fixtures = Fixtures(gameRepository = repository)
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        repository.updateGame(game.id) { game to Unit }
        fixtures.manager.reconcile(game.id)
        fixtures.changeDecision(game.id)
        val changed = repository.getGame(game.id)
        fixtures.clock.now = 7_000.milliseconds
        rejecting = true

        assertFailsWith<RuleContractViolationException> { fixtures.manager.reconcile(game.id) }

        assertEquals(changed, repository.getGame(game.id))
        assertEquals(0.milliseconds, fixtures.manager.getStatuses(game.id).getValue(playerId).time.baseRemaining)

        rejecting = false
        val next = fixtures.manager.reconcile(game.id).getValue(playerId)

        assertEquals(5_000.milliseconds, next.time.baseRemaining)
        assertEquals(18_000.milliseconds, repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))
    }

    /** 交易被採用之後才取消時，已換上新的計時器；再次校正不重複結算舊計時器。 */
    @Test
    fun `a write cancelled after adoption still hands the timers over`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        fixtures.repository.setGame(game)
        fixtures.manager.reconcile(game.id)
        fixtures.changeDecision(game.id)
        fixtures.clock.now = 7_000.milliseconds
        fixtures.repository.afterUpdateGame = {
            fixtures.repository.afterUpdateGame = null
            throw CancellationException("cancelled after adoption")
        }

        assertFailsWith<CancellationException> { fixtures.manager.reconcile(game.id) }

        assertEquals(18_000.milliseconds, fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))
        fixtures.clock.now = 8_000.milliseconds
        val next = fixtures.manager.reconcile(game.id).getValue(playerId)
        assertEquals(4_000.milliseconds, next.time.baseRemaining)
        assertEquals(18_000.milliseconds, next.time.reserveRemaining)
        assertEquals(18_000.milliseconds, fixtures.repository.getGame(game.id)!!.remainingReserveByPlayerId.getValue(playerId))
    }

    /** 在命令的寫入範圍內呼叫任何入口都被拒絕，不寫入任何場地，也不改變計時器；同場地與其他場地的命令都是。 */
    @Test
    fun `every entry point refuses to run inside a command`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = fixtures.ownTurnGame(playerId)
        val other = fixtures.reactionGame(Uuid.random())
        fixtures.repository.setGame(game)
        fixtures.repository.setGame(other)
        fixtures.manager.reconcile(game.id)
        fixtures.manager.reconcile(other.id)
        fixtures.changeDecision(game.id)
        fixtures.clock.now = 26_000.milliseconds
        val games = listOf(fixtures.repository.peekGame(game.id), fixtures.repository.peekGame(other.id))
        val statuses = fixtures.manager.getAllStatuses()
        val writes = fixtures.repository.writeCount
        val entries = listOf<Pair<String, suspend () -> Unit>>(
            "pause" to { fixtures.manager.pause(game.id) },
            "reconcile" to { fixtures.manager.reconcile(game.id) },
            "retire" to { fixtures.manager.retireAll(game.id) { it } },
            "claim" to { fixtures.claim() },
            "settle" to { fixtures.manager.settleAll() },
            "clear" to { fixtures.manager.clearAll() },
        )
        listOf(game.id, other.id).forEach { guardedId ->
            entries.forEach { (name, entry) ->
                withContext(CommandWriteGuard(gameId = guardedId, ruleSubmission = false)) {
                    assertFailsWith<IllegalStateException>("$name in $guardedId") { entry() }
                }

                assertEquals(writes, fixtures.repository.writeCount, name)
                assertEquals(games, listOf(fixtures.repository.peekGame(game.id), fixtures.repository.peekGame(other.id)), name)
                assertEquals(statuses, fixtures.manager.getAllStatuses(), name)
            }
        }
    }

    /**
     * 提供可控時間、repository 與 manager 的測試組合。
     *
     * @property gameRepository 管理器讀寫的倉庫。null 時用 [repository]。
     */
    private class Fixtures(private val gameRepository: GameRepository? = null) {
        /** 測試用權威遊戲倉庫。 */
        val repository = FakeGameRepository()

        /** 測試用可控單調時間來源。 */
        val clock = MutableMonotonicClock()

        /** 管理器讀寫的倉庫。 */
        private val writes: GameRepository get() = gameRepository ?: repository

        /** 受測的決策計時管理器。 */
        val manager = restartedManager()

        /** [claim] 交給接收者的認領，依交出順序。 */
        val delivered = mutableListOf<Pair<Uuid, List<TimedOutPlayerDecision>>>()

        /**
         * 建立共用同一 repository 與 clock 的新管理器，比照新的 server session。
         *
         * @return 管理器。
         */
        fun restartedManager() = GameDecisionTimerManager(
            gameRepository = writes,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )

        /**
         * 認領逾時，並把交出的認領記到 [delivered]。
         *
         * @return 本次交出的全部認領。
         */
        suspend fun claim(): List<TimedOutPlayerDecision> = manager.claimTimedOutDecisions(onClaimed = { gameId, claimed -> delivered += gameId to claimed })

        /**
         * 換掉 [gameId] 唯一玩家目前的決策，維持同一種決策：自己回合換掉摸到的牌，回應換成下一次回應機會。
         *
         * @param gameId 場地。
         */
        suspend fun changeDecision(gameId: Uuid) {
            writes.updateGame(gameId) { current ->
                val state = current!!.tableState
                val pending = state.pendingReaction
                val changed = if (pending != null) {
                    state.copy(turnPhase = TurnPhase.AwaitingDiscardReaction(pending.copy(id = Uuid.random())))
                } else {
                    state.copy(players = state.players.map { it.copy(hand = FakeHandFactory.create(lastDrawn = Tile.Honor.South)) })
                }
                current.copy(tableState = changed) to Unit
            }
        }

        /**
         * 建立指定合資格玩家的捨牌反應遊戲。
         *
         * @param eligiblePlayerIds 可回應捨牌反應的玩家識別碼。
         * @return 含指定待處理反應的測試遊戲。
         */
        fun reactionGame(vararg eligiblePlayerIds: Uuid): Game {
            val players = eligiblePlayerIds.map { FakeMahjongPlayerFactory.create(id = it) }
            return Game(
                tableState = FakeTableStateFactory.create(
                    players = players,
                    pendingReaction = PendingReaction(
                        discarderId = Uuid.random(),
                        tileId = Uuid.random(),
                        eligiblePlayerIds = eligiblePlayerIds.toSet(),
                        ronPlayerIds = eligiblePlayerIds.toSet(),
                        id = Uuid.random(),
                    ),
                ),
                flowConfig = GameFlowConfig(),
            )
        }

        /**
         * 建立單一玩家剛摸到牌、輪到自己一般回合的遊戲。
         *
         * @param playerId 玩家識別碼。
         * @return 該玩家持有摸牌且輪到自己回合的測試遊戲。
         */
        fun ownTurnGame(playerId: Uuid): Game {
            val player = FakeMahjongPlayerFactory.create(
                id = playerId,
                hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East),
            )
            return Game(
                tableState = FakeTableStateFactory.create(players = listOf(player)),
                flowConfig = GameFlowConfig(),
            )
        }

        /**
         * 建立單一玩家正在 [PlayerDecisionPhase.RULE_DECISION] 的遊戲。
         *
         * @param playerId 玩家識別碼。
         * @param timeSource 這個規則選擇步驟使用的思考時間來源。
         * @return 該玩家等待局前確認的測試遊戲。
         */
        fun ruleDecisionGame(
            playerId: Uuid,
            timeSource: RuleDecisionTimeSource = RuleDecisionTimeSource.RULE_DECISION_TIME,
        ): Game {
            val player = FakeMahjongPlayerFactory.create(id = playerId)
            return Game(
                tableState = FakeTableStateFactory.create(players = listOf(player)),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:step",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                        timeSource = timeSource,
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            )
        }
    }
}

/** 可由測試直接推進的單調時間來源。 */
private class MutableMonotonicClock : MonotonicClock {
    /** 目前回傳的單調時間。 */
    var now: Duration = Duration.ZERO

    /** 再讀幾次之後，下一次讀取丟出 [IllegalStateException]，丟出後恢復正常。null 時不丟。 */
    var failAfterCalls: Int? = null

    /** 回傳目前測試指定的單調時間。 */
    override fun now(): Duration {
        val remaining = failAfterCalls ?: return now
        if (remaining == 0) {
            failAfterCalls = null
            throw IllegalStateException("clock failure")
        }
        failAfterCalls = remaining - 1
        return now
    }
}
