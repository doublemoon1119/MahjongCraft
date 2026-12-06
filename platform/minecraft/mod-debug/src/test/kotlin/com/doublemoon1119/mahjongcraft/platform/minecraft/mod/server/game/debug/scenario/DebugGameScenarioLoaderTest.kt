package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.taiwan.TaiwanFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** [DebugGameScenarioLoader] 走權威儲存載入完整開局情境，被別的情境取代時整個指令停止。 */
class DebugGameScenarioLoaderTest {
    /** 單獨載入莊家起手有花的情境：權威儲存指派身分後仍以重讀的局面開啟局首選擇，載入器再交接計時並同步快照。 */
    @Test
    fun `a dealer flower load opens the round-start decision`() = runBlocking {
        val fixture = Fixture()

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER), result)
        val decision = assertNotNull(fixture.storedGame().pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_START, decision.timing)
        assertNotEquals(fixture.initialSnapshot, fixture.currentSnapshot())
        assertEquals(listOf(RecordingObserverVenueSynchronizer.Synchronization(fixture.tableId, correctDecision = false)), fixture.venueSynchronizer.synchronizations)
    }

    /** 重播之間別的情境換上新開局：舊指令不再呈現、不開局首選擇、不同步，新開局維持原樣。 */
    @Test
    fun `a stress replay replaced by another load stops`() = runBlocking {
        val fixture = Fixture()
        var replacement: Game? = null
        fixture.presenter.beforeCall = { call -> if (call == 2) replacement = fixture.replaceWithNextOpening() }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 3)

        assertIs<DebugGameScenarioLoadResult.Rejected>(result)
        assertEquals(2, fixture.presenter.calls)
        assertEquals(listOf(DebugGameScenarioSynchronization.PRESENTED, DebugGameScenarioSynchronization.SUPERSEDED), fixture.presenter.results)
        assertEquals(replacement, fixture.storedGame())
        assertEquals(fixture.initialSnapshot, fixture.currentSnapshot())
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /** 呈現後重讀到這一局、開窗前別的情境換上新開局：交易拒絕舊依據，新開局不開局首選擇，指令不同步。 */
    @Test
    fun `a load replaced between the re-read and the window stops`() = runBlocking {
        val fixture = Fixture()
        var replacement: Game? = null
        fixture.afterReRead = { replacement = fixture.replaceWithNextOpening() }

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Rejected("The table moved on before the round-start decision opened"), result)
        assertNull(fixture.storedGame().pendingRuleDecision)
        assertEquals(replacement, fixture.storedGame())
        assertEquals(fixture.initialSnapshot, fixture.currentSnapshot())
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /** 呈現後重讀到這一局、開窗前對局被移除：拒絕載入，不同步。 */
    @Test
    fun `a game removed before the window rejects the load`() = runBlocking {
        val fixture = Fixture()
        fixture.afterReRead = { fixture.gameRepository.removeTableState(fixture.tableId) }

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Rejected("The game was removed before the round-start decision opened"), result)
        assertEquals(fixture.initialSnapshot, fixture.currentSnapshot())
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /**
     * 記錄呼叫並依場地目前的對局決定是否呈現的呈現器，判斷方式與正式的 [DebugGameScenarioPresentationSynchronizer] 相同。
     *
     * @property store 權威儲存。
     */
    private class RecordingPresenter(private val store: AuthoritativeStateStore) : DebugGameScenarioPresenter {
        /** 呼叫次數。 */
        var calls = 0
            private set

        /** 每次呼叫的結果。 */
        val results = mutableListOf<DebugGameScenarioSynchronization>()

        /** 每次呼叫判斷前執行，收到這是第幾次呼叫。 */
        var beforeCall: suspend (Int) -> Unit = {}

        override fun synchronize(result: DebugGameScenarioResult): DebugGameScenarioSynchronization = runBlocking {
            calls++
            beforeCall(calls)
            val current = store.getGame(result.game.id)
            val presented = current?.matchId == result.game.matchId && current.openingGeneration == result.game.openingGeneration
            (if (presented) DebugGameScenarioSynchronization.PRESENTED else DebugGameScenarioSynchronization.SUPERSEDED).also(results::add)
        }
    }

    /** 以權威儲存、正式開窗用例與台灣麻將補花流程組成的載入器。 */
    private class Fixture {
        /** 情境輸入，提供開局前的對局與呼叫者。 */
        private val context = createRiichiScenarioContext()

        /** 呼叫者。 */
        val invokerId: Uuid = context.invokingPlayerId

        /** 牌桌。 */
        val tableId: Uuid = context.currentGame.id

        /** 權威儲存。 */
        val store = AuthoritativeStateStore()

        /** 權威對局存取。 */
        val gameRepository: GameRepository = componentValidatedGameRepository(store)

        /** 載入器重讀場地對局之後執行。 */
        var afterReRead: suspend () -> Unit = {}

        /** 載入器使用的對局存取：讀取場地對局之後執行 [afterReRead]。 */
        private val observedRepository = object : GameRepository by gameRepository {
            override suspend fun getGame(gameId: Uuid): Game? = gameRepository.getGame(gameId).also { afterReRead() }
        }

        /** 載入器同步的快照。 */
        private val snapshots = FakeGameSnapshotRepository()

        /** 開窗用例同步的快照，與 [snapshots] 分開，讓載入器自己的同步可以單獨觀察。 */
        private val decisionSnapshots = FakeGameSnapshotRepository()

        /** 載入前呼叫者已有的快照。載入器同步時會換成新局面的快照。 */
        val initialSnapshot: TableStateSnapshot

        /** 記錄載入器交接計時時的場地同步。 */
        val venueSynchronizer = RecordingObserverVenueSynchronizer()

        /** 呈現器。 */
        val presenter = RecordingPresenter(store)

        /** 台灣麻將的規則選擇流程。 */
        private val resolverRegistry = RuleDecisionResolverRegistry().apply {
            register(TaiwanFlowerRuleDecisionResolver)
            freeze()
        }

        /** 受測物件。 */
        val loader: DebugGameScenarioLoader

        init {
            val componentRegistry = bundledCoreExtensionRegistries().componentRegistry
            val visibilityPolicy = GameVisibilityPolicyImpl(scenarioModuleRegistry, componentRegistry = componentRegistry)
            initialSnapshot = visibilityPolicy.snapshotFor(context.currentGame, invokerId)
            runBlocking {
                store.load(AuthoritativeStateSnapshot(games = mapOf(tableId to context.currentGame)))
                snapshots.setSnapshot(invokerId, initialSnapshot)
                decisionSnapshots.setSnapshot(invokerId, initialSnapshot)
                PlayerMembershipRepositoryImpl().also { it.claim(invokerId, tableId) }
            }.let { membership ->
                val snapshotSynchronizer = GameSnapshotSynchronizer(
                    gameRepository = gameRepository,
                    snapshotRepository = snapshots,
                    visibilityPolicy = visibilityPolicy,
                )
                val decisionSnapshotSynchronizer = GameSnapshotSynchronizer(
                    gameRepository = gameRepository,
                    snapshotRepository = decisionSnapshots,
                    visibilityPolicy = visibilityPolicy,
                )
                val clock = object : MonotonicClock {
                    override fun now(): Duration = Duration.ZERO
                }
                loader = DebugGameScenarioLoader(
                    minecraftEnvironment = object : MinecraftEnvironment {
                        override val isDevelopment: Boolean = true
                    },
                    registry = DebugGameScenarioRegistry(),
                    validator = DebugGameScenarioValidator(scenarioModuleRegistry),
                    membershipRepository = membership,
                    gameRepository = observedRepository,
                    busyTracker = TablePresentationBusyTracker(ServerHolder(), TableLocationRegistry(), StorePresentationMatchLookup(store)),
                    presentationSynchronizer = presenter,
                    decisionAvailabilityService = GameDecisionAvailabilityService(
                        busyGate = FakeGamePresentationBusyGate(),
                        timerManager = GameDecisionTimerManager(gameRepository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock),
                        synchronizer = venueSynchronizer,
                    ),
                    snapshotSynchronizer = snapshotSynchronizer,
                    exclusions = GameEventExclusions(),
                    stateStore = store,
                    dispatchers = TestCoroutineDispatchers(),
                    moduleRegistry = scenarioModuleRegistry,
                    gameConfigPresentationRegistry = GameConfigPresentationRegistryImpl(resolverRegistry),
                    beginRuleDecisionUseCase = BeginRuleDecisionUseCase(
                        gameRepository = gameRepository,
                        moduleRegistry = scenarioModuleRegistry,
                        resolverRegistry = resolverRegistry,
                        snapshotSynchronizer = decisionSnapshotSynchronizer,
                        abortGameHandler = GameAbortHandler { _, reasonId, diagnostic -> fail("Unexpected match abort $reasonId: $diagnostic") },
                    ),
                    componentRegistry = componentRegistry,
                )
            }
        }

        /**
         * 呼叫者目前的快照。
         *
         * @return 快照儲存中呼叫者的快照。
         */
        suspend fun currentSnapshot(): TableStateSnapshot? = snapshots.getSnapshot(tableId, invokerId)

        /**
         * 場地目前的對局。
         *
         * @return 權威儲存中的對局。
         */
        suspend fun storedGame(): Game = assertNotNull(store.getGame(tableId))

        /**
         * 模擬別的情境換上：同一場的下一個開局。
         *
         * @return 換上後的權威對局。
         */
        suspend fun replaceWithNextOpening(): Game {
            gameRepository.updateGame(tableId) { game ->
                val current = assertNotNull(game)
                current.copy(openingGeneration = current.openingGeneration + 1L) to Unit
            }
            return storedGame()
        }
    }

    private companion object {
        /** 莊家起手有花、載入後要補花的情境。 */
        const val DEALER_FLOWER = "mahjongcraft:taiwan/debug/dealer_flower"
    }
}
