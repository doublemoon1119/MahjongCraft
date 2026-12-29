package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.observer.DefaultObserverViewProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverRole
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeRuntimeEndedException
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.FakeTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationAdmissionHistory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import net.minecraft.nbt.CompoundTag
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 由 Minecraft NBT 建立全新 server session 後繼續執行 Room／Game 流程的整合測試。 */
class AuthoritativeStateRecoveryIntegrationTest {
    /** 等待中的 Room 恢復後應重建 membership，並允許新玩家繼續加入。 */
    @Test
    fun `waiting room restores through NBT and accepts another player`() = runTest {
        val runtime = RuntimeFixture()
        val hostId = Uuid.random()
        val existingPlayerId = Uuid.random()
        val joiningPlayerId = Uuid.random()
        val room = Room(
            id = Uuid.random(),
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId, existingPlayerId),
        )

        runtime.restore(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        val result = JoinRoomUseCase(
            roomRepository = runtime.roomRepository,
            membershipRepository = runtime.memberships,
        )(room.id, joiningPlayerId)

        assertIs<Outcome.Success<Unit>>(result)
        assertEquals(room.id, runtime.memberships.getVenueId(hostId))
        assertEquals(room.id, runtime.memberships.getVenueId(existingPlayerId))
        assertEquals(room.id, runtime.memberships.getVenueId(joiningPlayerId))
        assertEquals(room.playerIds + joiningPlayerId, runtime.roomRepository.getRoom(room.id)?.playerIds)
    }

    /** 一般回合經 NBT 恢復後，當前玩家應能繼續摸牌。 */
    @Test
    fun `active turn restores through NBT and continues drawing`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        runtime.restore(runtime.snapshotWith(state))

        val result = runtime.drawTile(state.id, state.currentPlayer.id)

        assertIs<Outcome.Success<Unit>>(result)
        assertNotNull(runtime.gameRepository.getTableState(state.id)?.currentPlayer?.hand?.lastDrawn)
    }

    /** 停機保存的基本思考時間經 NBT 恢復後，同一個決策接續一次，保存隨之消耗。 */
    @Test
    fun `saved base time resumes once after an NBT restore`() = runTest {
        val clock = ManualMonotonicClock()
        val before = RuntimeFixture(clock)
        val state = before.createGame()
        before.restore(before.snapshotWith(state))
        assertIs<Outcome.Success<Unit>>(before.drawTile(state.id, state.currentPlayer.id))
        val full = before.timerManager.reconcile(state.id).getValue(state.currentPlayer.id).time.baseRemaining
        clock.now = 1.seconds
        before.timerManager.settleAll()
        val saved = before.snapshot()
        val decision = assertNotNull(saved.games.getValue(state.id).playerDecisionIdentity(state.currentPlayer.id, PlayerActionContextResolver()))
        assertEquals(mapOf(state.currentPlayer.id to InterruptedDecisionBase(decision, full - 1.seconds)), saved.games.getValue(state.id).interruptedBaseByPlayerId)

        val after = RuntimeFixture(clock)
        after.restore(saved)

        assertEquals(full - 1.seconds, after.timerManager.getStatuses(state.id).getValue(state.currentPlayer.id).time.baseRemaining)
        assertEquals(emptyMap(), after.gameRepository.getGame(state.id)?.interruptedBaseByPlayerId)
    }

    /**
     * 讀檔時第一桌先接續保存的基本思考時間、第二桌之後重新排定失敗：這次載入失敗，記憶體中的調整全部清掉，
     * 原檔維持原樣，之後的麻將寫入一律拒絕。
     */
    @Test
    fun `a failed reschedule keeps the save unchanged and disables mahjong`() = runTest {
        val clock = ManualMonotonicClock()
        val before = RuntimeFixture(clock)
        val first = before.createGame()
        before.restore(before.snapshotWith(first))
        assertIs<Outcome.Success<Unit>>(before.drawTile(first.id, first.currentPlayer.id))
        before.timerManager.reconcile(first.id)
        clock.now = 1.seconds
        before.timerManager.settleAll()
        val second = before.createGame()
        val source = before.snapshot().let { saved -> saved.copy(games = saved.games + before.snapshotWith(second).games) }
        val playerId = first.currentPlayer.id
        assertTrue(playerId in source.games.getValue(first.id).interruptedBaseByPlayerId)
        val failure = IllegalStateException("Presentation state unavailable")
        val after = RuntimeFixture(
            clock = clock,
            busyGate = object : GamePresentationBusyGate {
                override fun isBusy(gameId: Uuid): Boolean = if (gameId == second.id) throw failure else false
            },
        )
        var restoredTimers: Set<Uuid>? = null
        var restoredBase: Set<Uuid>? = null
        after.venueSync.onSynchronize = { venueId ->
            if (venueId == first.id) {
                restoredTimers = after.timerManager.getStatuses(first.id).keys
                restoredBase = after.snapshot().games.getValue(first.id).interruptedBaseByPlayerId.keys
            }
        }
        val saved = after.savedData(source)
        val original = saved.writeData(CompoundTag())

        val attached = after.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved }

        assertEquals(setOf(playerId), restoredTimers, "The first table resumes its saved timer before the second table fails")
        assertEquals(false, restoredBase?.contains(playerId), "The first table consumes its saved base time before the second table fails")
        assertFalse(attached)
        assertEquals(original, saved.writeData(CompoundTag()))
        assertEquals(AuthoritativeStateSnapshot(), after.snapshot())
        assertTrue(after.timerManager.getStatuses(first.id).isEmpty())
        assertNull(after.memberships.getVenueId(first.currentPlayer.id))
        assertFalse(after.dataStatus.isMahjongAvailable)
        assertTrue(after.rejectsWrites())
        saved.update(AuthoritativeStateSnapshot())
        assertEquals(original, saved.writeData(CompoundTag()), "The failed attach froze the save before clearing")
    }

    /** 脫離之後才到的寫入不進入保存容器，世界保存寫出脫離當下的內容。 */
    @Test
    fun `a commit after detach does not reach the save`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        assertTrue(runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved })
        val atDetach = saved.writeData(CompoundTag())

        runtime.persistence.detach()
        saved.update(AuthoritativeStateSnapshot())

        assertEquals(atDetach, saved.writeData(CompoundTag()))
    }

    /** 還沒開始接上就拆下：之後的接上在讀取資料之前拒絕。 */
    @Test
    fun `an attach after detach is rejected before loading`() = runTest {
        val runtime = RuntimeFixture()
        var loads = 0

        runtime.persistence.detach()

        assertFailsWith<IllegalStateException> {
            runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
                loads++
                runtime.savedData(AuthoritativeStateSnapshot())
            }
        }
        assertEquals(0, loads)
    }

    /** 讀取期間被拆下：不還原，讀到的容器凍結、不安裝，權威寫入結束，也不回報成資料問題。 */
    @Test
    fun `a container returned after detach is frozen and not installed`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        val original = saved.writeData(CompoundTag())
        var synchronizations = 0
        runtime.venueSync.onSynchronize = { synchronizations++ }

        val attached = runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
            runtime.persistence.detach()
            saved
        }

        assertFalse(attached)
        assertEquals(0, synchronizations, "Nothing is restored from a container returned after detach")
        assertTrue(runtime.dataStatus.problems.isEmpty())
        assertNull(runtime.persistence.characterSnapshot())
        assertFalse(saved.update(AuthoritativeStateSnapshot()))
        assertEquals(original, saved.writeData(CompoundTag()))
        assertEquals(AuthoritativeStateSnapshot(), runtime.snapshot())
        assertTrue(runtime.rejectsWrites())
    }

    /** 還原期間被拆下：存檔目標裝不上，容器凍結在原檔內容，權威寫入結束。 */
    @Test
    fun `a detach during restore leaves the container frozen and the store retired`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        val original = saved.writeData(CompoundTag())
        runtime.venueSync.onSynchronize = { runtime.persistence.detach() }

        val attached = runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved }

        assertFalse(attached)
        assertTrue(runtime.dataStatus.problems.isEmpty())
        assertFalse(saved.update(AuthoritativeStateSnapshot()))
        assertEquals(original, saved.writeData(CompoundTag()))
        assertEquals(AuthoritativeStateSnapshot(), runtime.snapshot())
        assertTrue(runtime.rejectsWrites())
    }

    /**
     * 結束時仍有發布許可沒結束：回報逾時，但照樣拆下、凍結容器並退休。
     *
     * 持有者在測試放行前不會結束，所以虛擬時間推進到時限時一定逾時。
     */
    @Test
    fun `retirement reports a publish permit still held at the deadline`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        assertTrue(runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved })
        val atRetire = saved.writeData(CompoundTag())
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = thread {
            runtime.store.withinPublishPermit {
                entered.countDown()
                release.await()
            }
        }
        entered.await()

        try {
            assertFalse(runtime.persistence.retire(100.milliseconds))
            assertFalse(saved.update(AuthoritativeStateSnapshot()))
            assertEquals(atRetire, saved.writeData(CompoundTag()))
            assertFalse(runtime.store.isAvailable)
            assertNull(runtime.persistence.characterSnapshot())
        } finally {
            release.countDown()
            holder.join()
        }
        assertTrue(runtime.persistence.retire(REVOKE_TIMEOUT), "A repeated retirement finds nothing in flight")
    }

    /**
     * 等待進行中發布許可時被取消：照樣擋下寫入並凍結容器，不必等持有者結束。
     *
     * 退休不經調度直接開始，在等待持有者之前就已撤銷，之後才取消它。
     */
    @Test
    fun `a cancelled retirement still freezes the container and refuses permits`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        assertTrue(runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved })
        val atRetire = saved.writeData(CompoundTag())
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = thread {
            runtime.store.withinPublishPermit {
                entered.countDown()
                release.await()
            }
        }
        entered.await()

        try {
            val retiring = launch(start = CoroutineStart.UNDISPATCHED) { runtime.persistence.retire(1.minutes) }
            assertFalse(retiring.isCompleted)
            assertNull(runtime.store.withinPublishPermit { Unit })
            retiring.cancelAndJoin()

            assertFalse(saved.update(AuthoritativeStateSnapshot()))
            assertEquals(atRetire, saved.writeData(CompoundTag()))
            assertNull(runtime.store.withinPublishPermit { Unit })
        } finally {
            release.countDown()
            holder.join()
        }
    }

    /** 不等待的柵欄：擋下寫入並凍結已接上的容器，但不退休，讀取與已發布的狀態照舊，不通知訂閱者。 */
    @Test
    fun `the fence freezes an attached container without retiring the store`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        assertTrue(runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) { saved })
        val atFence = saved.writeData(CompoundTag())
        val published = runtime.store.published.value

        runtime.persistence.fenceWithoutWaiting()

        assertFalse(saved.update(AuthoritativeStateSnapshot()))
        assertEquals(atFence, saved.writeData(CompoundTag()))
        assertNull(runtime.store.withinPublishPermit { Unit })
        assertTrue(runtime.rejectsWrites())
        assertTrue(runtime.store.isAvailable)
        assertSame(published, runtime.store.published.value)
    }

    /** 第一次還原被取消、脫離之後再嘗試還原：在讀取資料之前拒絕，權威狀態與麻將功能都不變。 */
    @Test
    fun `a restore after a cancelled attempt is rejected before loading`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        var loads = 0

        assertFailsWith<CancellationException> {
            runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
                loads++
                throw CancellationException("Server start cancelled")
            }
        }
        runtime.persistence.detach()
        assertFailsWith<IllegalStateException> {
            runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
                loads++
                saved
            }
        }

        assertEquals(1, loads)
        assertEquals(AuthoritativeStateSnapshot(), runtime.snapshot())
        assertTrue(runtime.dataStatus.isMahjongAvailable)
        assertEquals(emptyList(), runtime.dataStatus.problems)
    }

    /** 第一次還原讀不到存檔之後再嘗試還原：在讀取資料之前拒絕，不再回報資料問題。 */
    @Test
    fun `a restore after a failed attempt is rejected before loading`() = runTest {
        val runtime = RuntimeFixture()
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        var loads = 0

        val attached = runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
            loads++
            throw IllegalStateException("Unreadable save")
        }
        assertFalse(attached)
        val problems = runtime.dataStatus.problems
        assertFailsWith<IllegalStateException> {
            runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
                loads++
                saved
            }
        }

        assertEquals(1, loads)
        assertEquals(problems, runtime.dataStatus.problems)
    }

    /** 同一個執行期的呈現佇列開放過收件、之後關閉並處置時不還原存檔：在讀取資料之前拒絕，權威狀態與麻將功能都不變。 */
    @Test
    fun `a restore after presentation admission opened is rejected before loading`() = runTest {
        val queue = TablePresentationQueue(tickScheduler = FakeTickScheduler(), sessionState = EmptySessionState)
        queue.startSession(FakeServerThread())
        queue.close()
        queue.dispose(clearSession = false)
        val runtime = RuntimeFixture(presentationAdmission = queue)
        val saved = runtime.savedData(runtime.snapshotWith(runtime.createGame()))
        val before = runtime.snapshot()
        var loads = 0

        assertFailsWith<IllegalStateException> {
            runtime.persistence.attachOrDisable(REVOKE_TIMEOUT) {
                loads++
                saved
            }
        }

        assertEquals(0, loads)
        assertEquals(before, runtime.snapshot())
        assertTrue(runtime.dataStatus.isMahjongAvailable)
        assertEquals(emptyList(), runtime.dataStatus.problems)
    }

    /** 捨牌反應視窗經 NBT 恢復後，尚未回應的玩家應能提交 Pass。 */
    @Test
    fun `discard reaction restores through NBT and accepts response`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val discarder = state.players[0]
        val firstResponder = state.players[1]
        val secondResponder = state.players[2]
        val discardedTile = IdentifiedTile(Uuid.random(), Tile.Honor.East)
        val updatedFirstResponder = firstResponder.copy(
            hand = firstResponder.hand.copy(
                tiles = firstResponder.hand.tiles + List(2) { IdentifiedTile(Uuid.random(), Tile.Honor.East) },
            ),
        )
        val updatedDiscarder = discarder.copy(
            discardPile = (discarder.discardPile as RiichiDiscardPile).discard(DiscardEntry(tile = discardedTile)),
        )
        val pendingState = state.copy(
            players = state.players.map { player ->
                when (player.id) {
                    discarder.id -> updatedDiscarder
                    firstResponder.id -> updatedFirstResponder
                    else -> player
                }
            },
            discardOrder = state.discardOrder + discardedTile.id,
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = discarder.id,
                    tileId = discardedTile.id,
                    eligiblePlayerIds = setOf(firstResponder.id, secondResponder.id),
                    ronPlayerIds = setOf(firstResponder.id, secondResponder.id),
                    id = Uuid.random(),
                ),
            ),
        )
        runtime.restore(runtime.snapshotWith(pendingState))

        val result = runtime.respondToDiscard(pendingState.id, firstResponder.id)

        assertIs<Outcome.Success<Unit>>(result)
        assertEquals(
            expected = GameAction.Pass,
            actual = runtime.gameRepository.getTableState(pendingState.id)?.pendingReaction?.responses?.get(firstResponder.id),
        )
    }

    /** 搶槓反應視窗經 NBT 恢復後，尚未回應的玩家應能提交 Pass。 */
    @Test
    fun `chankan reaction restores through NBT and accepts response`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val declarer = state.players[0]
        val firstResponder = state.players[1]
        val secondResponder = state.players[2]
        val robbedTile = IdentifiedTile(Uuid.random(), Tile.Honor.White)
        val readyHand = Hand(
            tiles = listOf(
                Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Dot, 5), Tile.Numeric(Tile.Suit.Dot, 6), Tile.Numeric(Tile.Suit.Dot, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 8),
                Tile.Honor.White,
            ).map { IdentifiedTile(Uuid.random(), it) },
        )
        val pendingState = state.copy(
            players = state.players.map { player ->
                if (player.id == firstResponder.id) player.copy(hand = readyHand) else player
            },
            turnPhase = TurnPhase.AwaitingRobbingReaction(
                reaction = PendingRobbingReaction(
                    declarerId = declarer.id,
                    declaredAction = GameAction.Kan(
                        type = GameAction.KanType.ADDED_KAN,
                        tileId = robbedTile.id,
                        withTiles = List(3) { Uuid.random() },
                    ),
                    robbedTile = robbedTile,
                    eligiblePlayerIds = setOf(firstResponder.id, secondResponder.id),
                    id = Uuid.random(),
                ),
            ),
        )
        runtime.restore(runtime.snapshotWith(pendingState))

        val result = runtime.respondToRobbing(pendingState.id, firstResponder.id)

        assertIs<Outcome.Success<Unit>>(result)
        assertEquals(
            expected = GameAction.Pass,
            actual = runtime.gameRepository.getTableState(pendingState.id)?.pendingRobbingReaction?.responses?.get(firstResponder.id),
        )
    }

    /** 輪到 AI 的牌局經 NBT 恢復後，應保留策略 key 並解析出單一機械摸牌動作。 */
    @Test
    fun `ai turn restores through NBT and resolves next action`() = runTest {
        val runtime = RuntimeFixture()
        val playerIds = List(4) { Uuid.random() }
        val state = runtime.createGame(playerIds = playerIds)
        runtime.restore(runtime.snapshotWith(state, aiPlayerStrategyKeys = playerIds.associateWith { RandomAiStrategy.KEY }))

        val action = runtime.gameRepository.getGame(state.id)?.let { runtime.aiTurnDriver.capture(it) }?.let { runtime.aiTurnDriver.decide(it) }

        assertEquals(state.currentPlayer.id to GameCommand.Draw, action?.let { it.playerId to it.command })
        assertNull(runtime.memberships.getVenueId(state.currentPlayer.id))
        assertEquals(RandomAiStrategy.KEY, runtime.gameRepository.getGame(state.id)?.aiPlayerStrategyKeys?.get(state.currentPlayer.id))
    }

    /**
     * 規則選擇進行中經 NBT 恢復後，每位參與者看到的畫面都帶著只屬於自己的規則選擇。
     *
     * 選擇步驟未完成時流程會拒絕其他指令，因此恢復後的畫面少了這份內容，玩家會既收不到提示、也無法
     * 操作。內容只包含本人的輸入與提交，不包含其他玩家是否被詢問或已提交。
     */
    @Test
    fun `rule decision restores through NBT and stays private to each participant`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val confirming = state.players[0]
        val choosing = state.players[1]
        val choices = listOf("mahjongcraft:first", "mahjongcraft:second")
        val ruleDecision = PendingRuleDecision.open(
            step = RuleDecisionStep(
                stepId = "mahjongcraft:test_step",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(
                    confirming.id to RuleDecisionInputSpec.Confirmation,
                    choosing.id to RuleDecisionInputSpec.SingleChoice(choices),
                ),
            ),
            timing = RuleDecisionTiming.ROUND_START,
        )

        runtime.restore(
            source = runtime.snapshotWith(
                state = state,
                pendingRuleDecision = ruleDecision,
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(47.seconds)),
            ),
        )
        assertEquals(47.seconds, runtime.gameRepository.getGame(state.id)?.flowConfig?.ruleDecision?.base)

        val confirmingSnapshot = assertNotNull(
            actual = runtime.seatedView(state.id, confirming.id).ruleDecision,
            message = "confirming participant lost its rule decision across the restart",
        )
        val choosingSnapshot = assertNotNull(
            actual = runtime.seatedView(state.id, choosing.id).ruleDecision,
            message = "choosing participant lost its rule decision across the restart",
        )

        assertEquals(RuleDecisionSnapshot(ruleDecision.stepId, 0, RuleDecisionInputSpec.Confirmation, null), confirmingSnapshot)
        assertEquals(RuleDecisionSnapshot(ruleDecision.stepId, 0, RuleDecisionInputSpec.SingleChoice(choices), null), choosingSnapshot)
    }

    /** 沒有參與選擇步驟的玩家看不出誰被詢問、誰已提交，也取得不到任何參與者的輸入內容。 */
    @Test
    fun `restored rule decision hides participant input from non participants`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val participant = state.players[0]
        val bystander = state.players[1]
        val ruleDecision = PendingRuleDecision.open(
            step = RuleDecisionStep(
                stepId = "mahjongcraft:test_step",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(participant.id to RuleDecisionInputSpec.Confirmation),
            ),
            timing = RuleDecisionTiming.ROUND_START,
        ).copy(submissionsByPlayerId = mapOf(participant.id to RuleDecisionSubmission.Confirmed))

        runtime.restore(runtime.snapshotWith(state, pendingRuleDecision = ruleDecision))

        val bystanderSnapshot = assertNotNull(runtime.seatedView(state.id, bystander.id).ruleDecision)

        assertEquals(
            expected = RuleDecisionSnapshot(ruleDecision.stepId, 0, ownInputSpec = null, ownSubmission = null),
            actual = bystanderSnapshot,
            message = "a non participant must learn nothing about who is asked or who has answered",
        )
    }

    /** 沒有進行中的選擇步驟時，恢復後的畫面不帶任何規則選擇。 */
    @Test
    fun `restored view has no rule decision when no step is pending`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()

        runtime.restore(runtime.snapshotWith(state))

        state.players.forEach { player -> assertNull(runtime.seatedView(state.id, player.id).ruleDecision) }
    }

    /**
     * 經 NBT 恢復後，每位玩家的畫面只公開自己的手牌。其他人的立牌與未摸到的牌山維持隱藏。
     *
     * 隱藏的牌在畫面中保留 Uuid 但不帶牌面（`tile` 為 null），呈現層才能沿用同一個 entity 顯示成蓋牌。
     */
    @Test
    fun `restored views keep other hands and the wall concealed`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val observer = state.players[0]
        val opponent = state.players[1]

        runtime.restore(runtime.snapshotWith(state))

        val snapshot = runtime.seatedView(state.id, observer.id).game
        val ownHand = snapshot.players.single { it.id == observer.id }.hand
        val opponentHand = snapshot.players.single { it.id == opponent.id }.hand

        assertTrue(ownHand.standingTiles.isNotEmpty(), "the observer must still see its own dealt hand")
        assertTrue(ownHand.standingTiles.all { it.tile != null }, "the observer must see every tile it was dealt")
        assertTrue(opponentHand.standingTiles.isNotEmpty(), "an opponent hand must keep its tile identities")
        assertTrue(opponentHand.standingTiles.all { it.tile == null }, "an opponent hand must stay concealed")
        val liveWallTileIds = state.tileWall.getAllTiles().mapTo(mutableSetOf()) { it.id }
        val visibleWallTiles = snapshot.tileWall.tiles.filter { it.tile != null }

        assertTrue(
            actual = snapshot.tileWall.tiles.filter { it.id in liveWallTileIds }.all { it.tile == null },
            message = "undrawn wall tiles must stay concealed after a restart",
        )
        assertTrue(
            actual = visibleWallTiles.none { it.id in liveWallTileIds },
            message = "no live wall tile may become visible after a restart",
        )
        assertEquals(
            expected = state.riichiWallProgress().getDoraIndicators(state).first.mapTo(mutableSetOf()) { it.id },
            actual = visibleWallTiles.mapTo(mutableSetOf()) { it.id },
            message = "only the rule's revealed dead wall indicators may stay visible",
        )
    }

    /**
     * 已結束的對局經 NBT 恢復後，終局旗標與結算摘要必須原樣保留。
     *
     * 這些欄位是流程判斷「是否要回到房間」與「是否已結算過」的依據，遺失會讓新 session 重跑一次結算或
     * 讓桌子永遠停在對局狀態。
     */
    @Test
    fun `finished match restores its terminal state`() = runTest {
        val runtime = RuntimeFixture()
        val state = runtime.createGame()
        val finished = Game(
            tableState = state,
            flowConfig = GameFlowConfig(),
            isMatchOver = true,
            matchEndReasonId = BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED,
        )

        runtime.restore(AuthoritativeStateSnapshot(games = mapOf(state.id to finished)))

        val restored = assertNotNull(runtime.gameRepository.getGame(state.id))
        assertTrue(restored.isMatchOver, "a finished match must stay finished across a restart")
        assertEquals(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED, restored.matchEndReasonId)
    }

    /** 經 NBT 保存與恢復、重複恢復後，對局、玩家與牌張的組件值都不重新初始化或重抽。 */
    @Test
    fun `components survive repeated NBT restores unchanged`() = runTest {
        val runtime = RuntimeFixture()
        val created = runtime.createGame()
        val declarer = created.players.first()
        val declarationTile = declarer.hand.tiles.first()
        val state = created.copy(
            components = created.components.with(RiichiTableComponents.POT_POINTS, 3000),
            players = created.players.map { player ->
                if (player.id == declarer.id) {
                    player.copy(components = player.components.merge(riichiDeclarationComponents(declarationTile = declarationTile, isIppatsu = true)))
                } else {
                    player
                }
            },
        )

        var current = state
        repeat(2) {
            runtime.restore(runtime.snapshotWith(current))
            val restored = assertNotNull(runtime.gameRepository.getTableState(state.id))
            current = restored
            assertEquals(state.components, restored.components)
            assertEquals(state.players.map { it.components }, restored.players.map { it.components })
            assertEquals(state.tileWall.getAllTiles(), restored.tileWall.getAllTiles())
        }
    }

    /** 沒有任何呈現狀態可清除或修復的 session 狀態。 */
    private object EmptySessionState : TablePresentationSessionState<FakeServerThread> {
        override fun clearSession(): List<Pair<String, () -> Unit>> = emptyList()

        override fun fatalTeardown(): List<Pair<String, () -> Unit>> = emptyList()

        override fun hasRepairDebt(): Boolean = false

        override fun repair(world: FakeServerThread) = Unit
    }

    /**
     * 建立跨 persistence 與 server session 邊界的全新 runtime。
     *
     * @param clock 計時器使用的單調時間來源。
     * @param busyGate 重新排定決策時查詢的呈現狀態。
     * @param presentationAdmission 這個 runtime 的呈現佇列是否曾經開放收件。
     */
    private class RuntimeFixture(
        clock: MonotonicClock = MonotonicClockImpl(),
        busyGate: GamePresentationBusyGate = FakeGamePresentationBusyGate(),
        presentationAdmission: PresentationAdmissionHistory = PresentationAdmissionHistory { false },
    ) {
        /** 內建 persistence codec。 */
        private val codec = AuthoritativeStatePersistenceCodec(
            registries = bundledPersistenceRegistries(),
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )

        /** 日麻規則 registry。 */
        private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

        /** 全新 server session 的權威 store。 */
        val store = AuthoritativeStateStore()

        /** 恢復後使用的 Room repository。 */
        val roomRepository = RoomRepositoryImpl(store)

        /** 恢復後使用的 Game repository。 */
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

        /** 恢復後使用的 membership repository。 */
        val memberships = PlayerMembershipRepositoryImpl()

        /** 恢復後的 timer manager。 */
        val timerManager = GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )

        /**
         * 目前的權威狀態。
         *
         * @return 權威 snapshot。
         */
        suspend fun snapshot(): AuthoritativeStateSnapshot = store.snapshot()

        /** 重新排定決策後同步場地的出口，測試可在同步時觀察還原到一半的狀態。 */
        val venueSync = RecordingObserverVenueSynchronizer()

        /** 恢復後使用的 AI 策略。 */
        private val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(
            defaultKey = RandomAiStrategy.KEY,
            services = RegisteredAiStrategyServices(
                moduleRegistry = moduleRegistry,
                extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
                opponentModelRegistry = OpponentModelRegistry().apply { RiichiMahjongExtension.registerOpponentModels(this) },
                ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
            ),
        ).apply {
            registerBuiltInAiStrategies(this)
        }

        /** 這個 session 的權威狀態入口，以正式的恢復與清除元件讀入存檔與清除衍生狀態。 */
        private val authority = ServerSessionAuthority(
            store = store,
            memberships = memberships,
            games = gameRepository,
            rooms = roomRepository,
            decisionTimerManager = timerManager,
            decisionAvailabilityService = GameDecisionAvailabilityService(
                busyGate = busyGate,
                timerManager = timerManager,
                synchronizer = venueSync,
            ),
            offlineMatchPause = OfflineMatchPause(gameRepository, PlayerPresence.ALWAYS_ONLINE, clock),
            aiStrategies = RoomAiStrategies(aiStrategyRegistry, moduleRegistry),
        )

        /** 讀不到資料時回報的麻將資料狀態。 */
        val dataStatus = MahjongDataStatus()

        /** 以正式還原與清除流程接上保存容器的持久化。 */
        val persistence = AuthoritativeStatePersistence(
            codec = codec,
            authority = authority,
            characterRegistry = testCharacterRegistry(),
            dataStatus = dataStatus,
            presentationAdmission = presentationAdmission,
        )

        /**
         * 建立保存 [source] 的保存容器，模擬世界存檔中的原檔。
         *
         * @param source 存檔內容。
         * @return 保存容器。
         */
        fun savedData(source: AuthoritativeStateSnapshot): MahjongAuthoritativeSavedData = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply { update(source) }

        /**
         * 確認權威狀態是否拒絕寫入。
         *
         * @return 寫入被拒絕時為 true。
         */
        suspend fun rejectsWrites(): Boolean = try {
            store.update { state -> AuthoritativeStateUpdate(state, Unit) }
            false
        } catch (_: AuthoritativeRuntimeEndedException) {
            true
        }

        /** 正式的牌面裁切政策。 */
        private val visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

        /** 正式的觀察者畫面投影，投影失敗直接讓測試失敗。 */
        private val observerViews = DefaultObserverViewProjector(
            visibilityPolicy = visibilityPolicy,
            handReadinessVisibilityPolicy = HandReadinessVisibilityPolicy(moduleRegistry = moduleRegistry, visibilityPolicy = visibilityPolicy),
            spectatorHandAnalysisPolicy = SpectatorHandAnalysisPolicy(
                moduleRegistry = moduleRegistry,
                visibilityPolicy = visibilityPolicy,
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            ),
            moduleRegistry = moduleRegistry,
            failurePolicy = ExtensionFailurePolicy.Default,
            failureListener = { _, _, failure -> throw failure },
        )

        /** 以入座身分投影恢復後的 [gameId]，回傳 [observerId] 看到的對局畫面。 */
        suspend fun seatedView(gameId: Uuid, observerId: Uuid): ObserverBase.Game = assertIs<ObserverBase.Game>(
            value = observerViews.project(
                venue = checkNotNull(gameRepository.getGame(gameId)),
                gameRevision = 1L,
                observerId = observerId,
                role = ObserverRole.SEATED,
            ).base,
        )

        /** AI 決策解析器。 */
        val aiTurnDriver = AiTurnDriver(
            getLegalActionsUseCase = GetLegalActionsUseCase(gameRepository, moduleRegistry),
            aiStrategyRegistry = aiStrategyRegistry,
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            moduleRegistry = moduleRegistry,
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            commandResolver = AutomaticGameCommandResolver(moduleRegistry),
        )

        /**
         * 將 [source] 寫入 NBT，再由新 adapter 載入目前 runtime。
         *
         * @param source 要序列化並恢復的權威狀態快照。
         */
        suspend fun restore(source: AuthoritativeStateSnapshot) {
            val savedState = MahjongAuthoritativeSavedData.create(codec, testCharacterRegistry()).apply { update(source) }
            val nbt = savedState.writeData(CompoundTag())
            val restored = MahjongAuthoritativeSavedData.fromNbt(nbt, codec, testCharacterRegistry()).snapshot
            authority.installLoadedState(restored)
        }

        /**
         * 建立使用正式日麻 module 初始化的牌局。
         *
         * @param playerIds 牌局中的玩家 UUID。省略時建立四位隨機玩家。
         * @return 已初始化的牌桌狀態。
         */
        fun createGame(
            playerIds: List<Uuid> = List(4) { Uuid.random() },
        ): TableState = GameInitializer.initialize(
            id = Uuid.random(),
            playerIds = playerIds,
            module = moduleRegistry.getModule(RiichiRuleConfig()),
            randomness = testRoundRandomness(),
        ).initializeRuleComponents(moduleRegistry.getModule(RiichiRuleConfig()).id, bundledCoreExtensionRegistries().componentRegistry, random = testRoundRandomness().components).tableState

        /**
         * 將單一牌桌狀態包裝成權威 snapshot，可選帶上進行中的規則選擇步驟與 AI 玩家。
         *
         * @param state 要保存的牌桌狀態。
         * @param pendingRuleDecision 尚未完成的規則選擇資料。預設沒有選擇步驟。
         * @param aiPlayerStrategyKeys 由玩家 UUID 對應至 AI 策略 key 的映射。預設沒有 AI 玩家。
         * @param flowConfig 此對局的流程設定。玩家選擇步驟須明確提供規則選擇設定。
         * @return 僅包含此牌局的權威 snapshot。
         */
        fun snapshotWith(
            state: TableState,
            pendingRuleDecision: PendingRuleDecision? = null,
            aiPlayerStrategyKeys: Map<Uuid, String> = emptyMap(),
            flowConfig: GameFlowConfig = GameFlowConfig(),
        ): AuthoritativeStateSnapshot = AuthoritativeStateSnapshot(
            games = mapOf(
                pair = state.id to Game(
                    tableState = state,
                    flowConfig = flowConfig,
                    pendingRuleDecision = pendingRuleDecision,
                    aiPlayerStrategyKeys = aiPlayerStrategyKeys,
                ),
            ),
        )

        /**
         * 使用恢復後 repository 執行摸牌。
         *
         * @param gameId 牌局 UUID。
         * @param playerId 提交摸牌的玩家 UUID。
         * @return 摸牌 use case 的結果。
         */
        suspend fun drawTile(gameId: Uuid, playerId: Uuid): Outcome<Unit, *> = DrawTileUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            ruleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
            presentationPublisher = FakeGamePresentationPublisher(),
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )(gameId, playerId)

        /**
         * 使用恢復後 repository 提交捨牌反應 Pass。
         *
         * @param gameId 牌局 UUID。
         * @param playerId 提交反應的玩家 UUID。
         * @return 捨牌反應 use case 的結果。
         */
        suspend fun respondToDiscard(gameId: Uuid, playerId: Uuid): Outcome<Unit, *> = RespondToDiscardUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = HandSortPreferenceStore(),
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationHandoff = WinPresentationHandoff(),
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
                RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
                freeze()
            },
            postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply { freeze() },
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )(
            gameId = gameId,
            playerId = playerId,
            action = GameAction.Pass,
            reactionId = checkNotNull(gameRepository.getTableState(gameId)?.pendingReaction).id,
        )

        /**
         * 使用恢復後 repository 提交搶槓反應 Pass。
         *
         * @param gameId 牌局 UUID。
         * @param playerId 提交反應的玩家 UUID。
         * @return 搶槓反應 use case 的結果。
         */
        suspend fun respondToRobbing(gameId: Uuid, playerId: Uuid): Outcome<Unit, *> = RespondToRobbingUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationHandoff = WinPresentationHandoff(),
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
                RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
                freeze()
            },
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )(gameId, playerId, GameAction.Pass, reactionId = checkNotNull(gameRepository.getTableState(gameId)?.pendingRobbingReaction).id)
    }

    /** 可由測試直接推進的單調時間來源。 */
    private class ManualMonotonicClock : MonotonicClock {
        /** 目前回傳的單調時間。 */
        var now: Duration = Duration.ZERO

        override fun now(): Duration = now
    }

    private companion object {
        /** 接上失敗時等待進行中發布許可的上限。 */
        val REVOKE_TIMEOUT: Duration = 1.seconds
    }
}
