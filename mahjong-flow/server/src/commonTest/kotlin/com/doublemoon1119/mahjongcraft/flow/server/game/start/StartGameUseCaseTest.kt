package com.doublemoon1119.mahjongcraft.flow.server.game.start

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ControlledGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.guarding
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteSequenceClosedException
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentEffectContext
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRollRequest
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningCompletion
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningContext
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningStep
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.opening.RiichiWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * [StartGameUseCase] 的單元測試類別。
 *
 * 驗證開局的業務邏輯，包含房間驗證、桌況初始化、Room→Game 的識別碼搬家與開局呈現。
 */
class StartGameUseCaseTest {

    /** 開局操作人的玩家識別碼。 */
    private val hostId = Uuid.random()

    /** 房間內三位訪客的玩家識別碼。 */
    private val guestIds = List(3) { Uuid.random() }

    /** 測試房間及開局後對局共用的識別碼。 */
    private val roomId = Uuid.random()

    /**
     * 建立所有訪客皆已準備的測試房間。
     *
     * @param gameConfig 測試房間使用的遊戲設定。
     * @return 房主與三位已準備訪客組成的測試房間。
     */
    private fun readyRoom(gameConfig: GameConfig = GameConfig(RiichiRuleConfig())): Room = Room(
        id = roomId,
        hostId = hostId,
        gameConfig = gameConfig,
        playerIds = listOf(hostId) + guestIds,
        readyPlayerIds = guestIds,
    )

    /**
     * 使用權威狀態儲存與記憶體替身組成的開局測試環境。
     *
     * @property moduleRegistry 測試所使用的規則登記。
     * @param historyRecordingEnabled 是否記錄本次開局的歷史事實。
     * @param resolverRegistry 規則提供的局前選擇流程。
     * @param componentRegistry 開局使用的組件定義。
     * @param seatFailure 排入入座呈現時丟出的失敗。null 時照常排入。
     */
    private class Fixtures(
        val moduleRegistry: MahjongModuleRegistryImpl = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        historyRecordingEnabled: Boolean = false,
        resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
        componentRegistry: ComponentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        seatFailure: Throwable? = null,
    ) {
        /** 同時保存測試房間與對局的權威狀態。 */
        val store = AuthoritativeStateStore(historyRecordingEnabled = historyRecordingEnabled, enforcesVenueWriteProofs = true)

        /** 測試用房間資料倉庫。 */
        val roomRepo = RoomRepositoryImpl(store)

        /** 測試用對局資料倉庫。 */
        val gameRepo = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

        /** 測試用手牌排序偏好儲存。 */
        val handSortPreferenceStore = HandSortPreferenceStore()

        /** 記錄呈現要求的發布替身。 */
        val presentationPublisher = FakeGamePresentationPublisher()

        /** 受測開局用例。 */
        val useCase = StartGameUseCase(
            authoritativeStateStore = store,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = object : GamePresentationPublisher by presentationPublisher {
                override fun publishGameStarted(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) {
                    seatFailure?.let { throw it }
                    presentationPublisher.publishGameStarted(gameId, matchId, openingGeneration, roundSerial, seatedPlayerIds)
                }
            },
            componentRegistry = componentRegistry,
            resolverRegistry = resolverRegistry,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
    }

    /**
     * 解析牌的效果時丟錯的組件定義，其餘委派給 [delegate]。查詢開局就公開的牌牆牌會解析每張牌的效果。
     *
     * @property delegate 實際的組件定義。
     */
    private class FailingTileEffects(private val delegate: ComponentRegistry) : ComponentRegistry by delegate {
        /** 解析牌的效果的次數。 */
        var tileEffectCalls = 0
            private set

        override fun resolveEffects(context: ComponentEffectContext<*>): ComponentSet {
            if (context.ownerType == BuiltInComponentOwners.TILE) {
                tileEffectCalls++
                error("Tile effect failed")
            }
            return delegate.resolveEffects(context)
        }
    }

    /** 查詢開局就公開的牌牆牌時擴充丟錯：開局被規則拒絕，房間保持原狀，沒有開局呈現。 */
    @Test
    fun `a failing public wall tile lookup rejects the start`() = runTest {
        val fixtures = Fixtures(componentRegistry = FailingTileEffects(bundledCoreExtensionRegistries().componentRegistry))
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)

        val result = fixtures.useCase(roomId, hostId)

        val error = assertIs<RoomError.StartRejectedByRule>((result as Outcome.Error).error)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, error.reasonId)
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertNull(fixtures.presentationPublisher.getPublishedWallStructureContext(roomId))
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
    }

    /** 要求立即提交時，權威狀態忙碌就立即拒絕開局，不等待、不寫入，房間維持原狀。 */
    @Test
    fun `an immediate start refuses a busy store without waiting`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            fixtures.store.update { state ->
                release.await()
                AuthoritativeStateUpdate(state, Unit)
            }
        }
        try {
            val starting = async(start = CoroutineStart.UNDISPATCHED) { fixtures.useCase(roomId, hostId, requireImmediateCommit = true) }

            assertTrue(starting.isCompleted, "An immediate start must not wait for the authoritative lock")
            assertEquals(Outcome.Error(RoomError.RoomLayoutConflict(roomId)), starting.await())
        } finally {
            release.complete(Unit)
            holder.join()
        }
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount, "the refused attempt released its venue")
    }

    /** 另一個場地的寫入正持有權威狀態的交易時，立即開局不等待、回報版面衝突，也不留下自己場地的登記；交易結束後同一個開局成功。 */
    @Test
    fun `an immediate start refuses store contention from another venue and succeeds afterwards`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        val otherVenue = Uuid.random()
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            fixtures.store.venueWrites.write(otherVenue) {
                fixtures.store.update { state ->
                    release.await()
                    AuthoritativeStateUpdate(state, Unit)
                }
            }
        }

        val starting = async(start = CoroutineStart.UNDISPATCHED) { fixtures.useCase(roomId, hostId, requireImmediateCommit = true) }

        assertTrue(starting.isCompleted, "An immediate start must not wait for another venue's transaction")
        assertEquals(Outcome.Error(RoomError.RoomLayoutConflict(roomId)), starting.await())
        assertEquals(1, fixtures.store.venueWrites.registeredVenueCount, "only the other venue stays registered")
        release.complete(Unit)
        holder.join()
        assertEquals(Outcome.Success(roomId), fixtures.useCase(roomId, hostId, requireImmediateCommit = true))
        assertNotNull(fixtures.gameRepo.getGame(roomId))
    }

    /** 同一個場地正被其他寫入持有時，立即開局不等待、回報版面衝突，也不打斷持有者；寫入關閉後改為丟出關閉，不當成忙碌。 */
    @Test
    fun `an immediate start reports a held venue as busy and a closed sequence as closed`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) { fixtures.store.venueWrites.write(roomId) { release.await() } }

        val starting = async(start = CoroutineStart.UNDISPATCHED) { fixtures.useCase(roomId, hostId, requireImmediateCommit = true) }

        assertTrue(starting.isCompleted, "An immediate start must not wait for the venue")
        assertEquals(Outcome.Error(RoomError.RoomLayoutConflict(roomId)), starting.await())
        assertTrue(holder.isActive)
        release.complete(Unit)
        holder.join()
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))

        fixtures.store.venueWrites.close()
        assertFailsWith<VenueWriteSequenceClosedException> { fixtures.useCase(roomId, hostId, requireImmediateCommit = true) }
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
    }

    /** 排入入座呈現時丟出一般失敗：開局已提交並回報成功，失敗只交給權威狀態的回報。 */
    @Test
    fun `an ordinary opening publish failure keeps the committed start`() = runTest {
        val fixtures = Fixtures(seatFailure = IllegalStateException("seat publish failed"))
        fixtures.roomRepo.setRoom(readyRoom())

        assertEquals(Outcome.Success(roomId), fixtures.useCase(roomId, hostId))

        assertNotNull(fixtures.gameRepo.getGame(roomId))
        assertNull(fixtures.roomRepo.getRoom(roomId))
    }

    /** 在遊戲推進的守門下開局而不准許時，開局沒有提交：房間保持原狀，沒有對局與開局呈現；准許之後照常開局。 */
    @Test
    fun `a start held by gameplay admission does not commit`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        val admission = ControlledGameplayAdmission(initiallyOpen = false)

        assertNull(admission.guarding { fixtures.useCase(roomId, hostId) })

        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))

        admission.open()
        assertEquals(Outcome.Success(roomId), admission.guarding { fixtures.useCase(roomId, hostId) })
        assertNotNull(fixtures.gameRepo.getGame(roomId))
    }

    /** 規則不砌實體牌牆時不查詢開局就公開的牌牆牌，開局照常。 */
    @Test
    fun `a wallless start does not look up public wall tiles`() = runTest {
        val componentRegistry = FailingTileEffects(bundledCoreExtensionRegistries().componentRegistry)
        val fixtures = Fixtures(componentRegistry = componentRegistry)
        fixtures.roomRepo.setRoom(readyRoom(GameConfig(RiichiRuleConfig(buildsWall = false))))

        assertTrue(fixtures.useCase(roomId, hostId) is Outcome.Success)

        assertEquals(0, componentRegistry.tileEffectCalls)
        assertEquals(emptySet(), assertNotNull(fixtures.presentationPublisher.getPublishedWallStructureContext(roomId)).revealedTileIds)
    }

    /**
     * 局前選擇視窗與新局在同一筆交易提交：沒有任何時刻能讀到尚未開窗的新局。開局呈現的預備在提交前取得、開局發牌排入後才釋放。
     */
    @Test
    fun `the round start window is committed with the new game`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(RoundStartAutoResolver))
        fixtures.roomRepo.setRoom(readyRoom())
        var commits = 0
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    commits++
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )
        var commitsAtReservation: Int? = null
        fixtures.presentationPublisher.onReserveOpening = { commitsAtReservation = commits }

        assertTrue(fixtures.useCase(roomId, hostId) is Outcome.Success)

        val decision = assertNotNull(fixtures.gameRepo.getGame(roomId)?.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_START, decision.timing)
        val events = fixtures.store.snapshot().historyRecordingState.pendingEvents
        assertTrue(events.first().fact is HistoryFact.MatchStarted)
        assertEquals(RoundStartAutoResolver.STEP_ID, (events.last().fact as HistoryFact.RuleDecisionStarted).stepId)
        assertEquals(1, events.map { it.transactionFirstSequence }.distinct().size)
        assertEquals(0, commitsAtReservation)
        assertEquals(1, commits)
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED_AFTER_DEAL),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(roomId),
        )
    }

    /** 開窗時規則違反契約：沒有開局，房間保持原狀，沒有牌譜事實、快照、事件或呈現；開局呈現的預備仍會釋放。 */
    @Test
    fun `a rule contract violation at the round start leaves the room intact`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(RoundStartUntimedResolver))
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)

        val result = fixtures.useCase(roomId, hostId)

        assertIs<RoomError.StartRejectedByRule>((result as Outcome.Error).error)
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertTrue(fixtures.store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(roomId),
        )
    }

    /**
     * 規則在第一次開局時違反契約，另一次開局排在它後面等同一個場地：失敗的開局保留房間並回報被規則拒絕，排在後面的開局照常開成，
     * 失敗不中止也不改動它；牌譜只有後一場的開局事實。
     */
    @Test
    fun `a start rejected by the rule leaves the room to the start queued behind it`() = runTest {
        val resolver = UntimedOnceResolver()
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(resolver))
        fixtures.roomRepo.setRoom(readyRoom())
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) { fixtures.store.venueWrites.write(roomId) { release.await() } }
        val rejected = async(start = CoroutineStart.UNDISPATCHED) { fixtures.useCase(roomId, hostId) }
        val succeeding = async(start = CoroutineStart.UNDISPATCHED) { fixtures.useCase(roomId, hostId) }
        assertFalse(rejected.isCompleted)
        assertFalse(succeeding.isCompleted)

        release.complete(Unit)
        holder.join()

        assertIs<RoomError.StartRejectedByRule>(assertIs<Outcome.Error<RoomError>>(rejected.await()).error)
        assertEquals(Outcome.Success(roomId), succeeding.await())
        assertEquals(2, resolver.calls)
        val game = assertNotNull(fixtures.gameRepo.getGame(roomId))
        assertNull(game.pendingRuleDecision)
        assertNull(fixtures.roomRepo.getRoom(roomId))
        val events = fixtures.store.snapshot().historyRecordingState.pendingEvents
        assertEquals(1, events.count { it.fact is HistoryFact.MatchStarted })
        assertTrue(events.all { it.matchId == game.matchId })
        assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /** 第一次開局時給出沒有時間設定、會違反契約的局前選擇，之後不開選擇。 */
    private class UntimedOnceResolver : RuleDecisionResolver by RoundStartUntimedResolver {
        /** 被要求開局前選擇的次數。 */
        var calls = 0
            private set

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = RoundStartUntimedResolver.begin(timing, tableState, ruleModule).takeIf { timing == RuleDecisionTiming.ROUND_START && calls++ == 0 }
    }

    /** 驗證第三方多輪程序的結果只計算一次，並由同一份記錄呈現及保存牌譜。 */
    @Test
    fun `multi roll opening records actors and results in one authoritative transaction`() = runTest {
        val registry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(
                    configClass = RiichiRuleConfig::class,
                    id = "example:multi_roll",
                    factory = { config, id ->
                        object : MahjongRuleModule<RiichiRuleConfig> by RiichiRuleModule(id, config) {
                            override fun createRoundOpeningProcedure(playerCount: Int): RoundOpeningProcedure = object : RoundOpeningProcedure {
                                override val supportedDiceCounts = setOf(2, 3)

                                override fun next(context: RoundOpeningContext): RoundOpeningStep = when (context.rolls.size) {
                                    0 -> RoundOpeningStep.Roll(OpeningDiceRollRequest(context.playerIdsInTurnOrder[0], 2))
                                    1 -> RoundOpeningStep.Roll(OpeningDiceRollRequest(context.playerIdsInTurnOrder[1], 3))
                                    else -> RoundOpeningStep.Complete(
                                        result = RoundOpeningCompletion(
                                            dealerPlayerId = context.playerIdsInTurnOrder[1],
                                            wallOpening = RiichiWallOpeningPolicy.resolve(context.rolls[0].dice),
                                        ),
                                    )
                                }
                            }
                        }
                    },
                ),
            )
        }
        val fixtures = Fixtures(registry, historyRecordingEnabled = true)
        fixtures.roomRepo.setRoom(readyRoom())

        assertTrue(fixtures.useCase(roomId, hostId) is Outcome.Success)

        val table = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        val rolls = table.openingDiceRolls
        assertEquals(listOf(0, 1), rolls.map { it.rollIndex })
        assertEquals(listOf(2, 3), rolls.map { it.dice.values.size })
        assertEquals(table.players.take(2).map { it.id }, rolls.map { it.playerId })
        assertEquals(table.players[1].id, table.dealerPlayerId)
        assertEquals(0, table.players[1].initialSeatIndex)
        assertEquals(rolls, fixtures.presentationPublisher.getPublishedOpeningRolls(roomId))
        assertEquals(listOf(2, 3), fixtures.presentationPublisher.getPublishedInitialDeal(roomId)?.openingDiceCounts)
        val events = fixtures.store.snapshot().historyRecordingState.pendingEvents
        assertTrue(events.first().fact is HistoryFact.MatchStarted)
        assertEquals(rolls, events.mapNotNull { (it.fact as? HistoryFact.DiceRolled)?.roll })
        assertEquals(rolls.map { it.playerId }, events.filter { it.fact is HistoryFact.DiceRolled }.map { it.actorPlayerId })
        assertEquals(1, events.map { it.transactionFirstSequence }.distinct().size)
    }

    /** 規則要求不存在的玩家擲骰時，開局交易不留下半成品或通知。 */
    @Test
    fun `invalid opening leaves the room intact without partial history or notifications`() = runTest {
        val registry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(
                    configClass = RiichiRuleConfig::class,
                    id = "example:invalid_opening",
                    factory = { config, id ->
                        object : MahjongRuleModule<RiichiRuleConfig> by RiichiRuleModule(id, config) {
                            override fun createRoundOpeningProcedure(playerCount: Int): RoundOpeningProcedure = object : RoundOpeningProcedure {
                                override val supportedDiceCounts = setOf(2)

                                override fun next(context: RoundOpeningContext): RoundOpeningStep = RoundOpeningStep.Roll(OpeningDiceRollRequest(Uuid.random(), 2))
                            }
                        }
                    },
                ),
            )
        }
        val fixtures = Fixtures(registry, historyRecordingEnabled = true)
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)

        assertFailsWith<IllegalArgumentException> { fixtures.useCase(roomId, hostId) }

        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertTrue(fixtures.store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        assertTrue(fixtures.presentationPublisher.getPublishedOpeningRolls(roomId).isEmpty())
    }

    /**
     * 驗證房間準備完成時，開局成功並將識別碼從 Room 搬家到 Game。
     */
    @Test
    fun `test start game moves room id to game repository`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        val result = fixtures.useCase(roomId, hostId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(roomId, result.value)

        assertNull(fixtures.roomRepo.getRoom(roomId), "Room should be removed once the game has started.")
        val tableState = fixtures.gameRepo.getTableState(roomId)
        assertNotNull(tableState, "A TableState should be created at the same id as the room.")
        assertEquals(roomId, tableState.id)
        assertEquals(setOf(hostId) + guestIds.toSet(), tableState.players.map { it.id }.toSet())
        assertEquals(0L, fixtures.gameRepo.getGame(roomId)?.openingGeneration, "A new match starts at the first opening generation")
    }

    /** 同一個房間結束一場後再開新一場，規則資料從初值開始，不承接上一場的供託或玩家狀態。 */
    @Test
    fun `a new match starts from initial rule components`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        fixtures.useCase(roomId, hostId)
        val first = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        fixtures.gameRepo.setTableState(first.copy(components = first.components.with(RiichiTableComponents.POT_POINTS, 3000)))
        fixtures.gameRepo.removeTableState(roomId)
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val second = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        assertEquals(0L, fixtures.gameRepo.getGame(roomId)?.openingGeneration)
        assertEquals(0, second.riichiPotPoints())
        assertEquals(RiichiWallProgress(), second.riichiWallProgress())
        assertTrue(second.players.all { it.riichiDeclaration == null && it.components[RiichiPlayerComponents.PERMANENT_FURITEN] == null })
        assertTrue(second.tileWall.getAllTiles().none { tile -> first.tileWall.getAllTiles().any { it.id == tile.id } })
    }

    /** 驗證開局時依流程設定為所有玩家初始化整場共用的剩餘保留思考時間。 */
    @Test
    fun `test start game initializes reserve time for all players`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(
            room = readyRoom(
                gameConfig = GameConfig(
                    ruleConfig = RiichiRuleConfig(),
                    flowConfig = GameFlowConfig(
                        timeControl = ActionTimeControl.Custom(base = 5.seconds, reserve = 37.seconds),
                    ),
                ),
            ),
        )

        assertTrue(fixtures.useCase(roomId, hostId) is Outcome.Success)

        val game = assertNotNull(fixtures.gameRepo.getGame(roomId))
        assertEquals(game.tableState.players.associate { it.id to 37_000.milliseconds }, game.remainingReserveByPlayerId)
    }

    /** 開局一開始就啟用的自動操作與新的對局在同一筆交易寫入。 */
    @Test
    fun `initial automatic controls are committed with the new game`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        val controls = mapOf(hostId to setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))

        assertTrue(fixtures.useCase(roomId, hostId, expectedRoom = room, initialAutomaticControls = controls) is Outcome.Success)

        assertEquals(controls, assertNotNull(fixtures.gameRepo.getGame(roomId)).enabledAutomaticControlIdsByPlayerId)
    }

    /**
     * 開局一開始就啟用的自動操作不符合時，開局以呼叫端錯誤失敗，房間不變：
     *
     * - 對象是 AI 或不在房間；
     * - 控制集合為空或含規則不支援的控制；
     * - 沒有提供預期的房間。
     */
    @Test
    fun `invalid initial automatic controls leave the room intact`() = runTest {
        val aiId = guestIds.last()
        val room = readyRoom().copy(aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"))
        val tsumogiri = setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)
        val cases = listOf(
            mapOf(aiId to tsumogiri) to room,
            mapOf(Uuid.random() to tsumogiri) to room,
            mapOf(hostId to emptySet<String>()) to room,
            mapOf(hostId to setOf("mahjongcraft:unsupported")) to room,
            mapOf(hostId to tsumogiri) to null,
        )
        cases.forEach { (controls, expectedRoom) ->
            val fixtures = Fixtures()
            fixtures.roomRepo.setRoom(room)

            assertFailsWith<IllegalArgumentException> {
                fixtures.useCase(roomId, hostId, expectedRoom = expectedRoom, initialAutomaticControls = controls)
            }

            assertEquals(room, fixtures.roomRepo.getRoom(roomId), "$controls")
            assertNull(fixtures.gameRepo.getGame(roomId), "$controls")
        }
    }

    /** 驗證開局時房間登記的 AI 玩家與策略會帶進 Game。 */
    @Test
    fun `test start game carries room ai strategy keys into the game`() = runTest {
        val fixtures = Fixtures()
        val aiId = guestIds.last()
        fixtures.roomRepo.setRoom(readyRoom().copy(aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random")))

        assertTrue(fixtures.useCase(roomId, hostId) is Outcome.Success)

        val game = assertNotNull(fixtures.gameRepo.getGame(roomId))
        assertEquals(mapOf(aiId to "mahjongcraft:random"), game.aiPlayerStrategyKeys)
    }

    /** 開局的提交通知丟出嚴重錯誤時，座位與發牌呈現仍完成，錯誤在收尾後才往外丟。 */
    @Test
    fun `a fatal commit notification is rethrown after the opening finishes`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw StartFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        val adopted = mutableListOf<Pair<Uuid, Uuid>>()
        val matchId = Uuid.random()

        assertFailsWith<StartFatalError> {
            fixtures.useCase(roomId, hostId, matchId = matchId, onAdopted = { gameId, adoptedMatch -> adopted += gameId to adoptedMatch })
        }

        assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertNotNull(fixtures.presentationPublisher.getPublishedGameStartedSeating(roomId))
        assertEquals(listOf(roomId to matchId), adopted, "The adoption is reported before the error leaves")
    }

    /** 開局被採用時以這一場的場次通知一次，通知時開局呈現已排入；被拒時不通知。 */
    @Test
    fun `only an adopted start notifies with its match`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        val adopted = mutableListOf<Pair<Uuid, Uuid>>()
        val matchId = Uuid.random()
        var dealQueuedAtAdoption = false
        val record: (Uuid, Uuid) -> Unit = { gameId, adoptedMatch ->
            adopted += gameId to adoptedMatch
            dealQueuedAtAdoption = fixtures.presentationPublisher.getPublishedInitialDeal(roomId) != null
        }

        assertIs<Outcome.Error<RoomError>>(fixtures.useCase(roomId, Uuid.random(), onAdopted = record))
        assertEquals(emptyList(), adopted)

        assertIs<Outcome.Success<Uuid>>(fixtures.useCase(roomId, hostId, matchId = matchId, onAdopted = record))
        assertEquals(listOf(roomId to matchId), adopted)
        assertTrue(dealQueuedAtAdoption, "the opening presentation is queued before the adoption is reported")
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class StartFatalError : Error("start fatal error")

    /**
     * 驗證開局後座位傳送呈現收到依 `TableState.players` 固定座位順序排列的完整玩家清單。
     */
    @Test
    fun `test start game publishes game started seating in seat order`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val tableState = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        val seating = fixtures.presentationPublisher.getPublishedGameStartedSeating(roomId)
        assertEquals(tableState.players.map { it.id }, seating)
    }

    /**
     * 驗證開局呈現牌牆結構時，同時帶上開局當下就該公開翻面的王牌 Uuid 集合（日麻的第一張寶牌指示牌）
     * ——不是空集合，代表 [StartGameUseCase] 依組件結果送出已公開且正面朝上的牌。
     */
    @Test
    fun `test start game publishes the first revealed dead wall tile`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val wallContext = assertNotNull(fixtures.presentationPublisher.getPublishedWallStructureContext(roomId))
        val revealedTileIds = wallContext.revealedTileIds
        assertNotNull(revealedTileIds)
        assertEquals(1, revealedTileIds.size)
        assertTrue(wallContext.isNewOpening)
    }

    /**
     * 開局呈現排入期間，同一場地的另一筆寫入（移除這一場並清桌）排在後面：入座、牌牆、骰子與發牌全部排入之後，那筆寫入才取得場地。
     */
    @Test
    fun `a cleanup queued during the opening runs after every opening item`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        val order = mutableListOf<String>()
        var cleanup: Job? = null
        fixtures.presentationPublisher.onPresented = { operation, _ ->
            order += operation
            if (cleanup == null) {
                val queued = launch(start = CoroutineStart.UNDISPATCHED) {
                    fixtures.store.writeVenueFor(roomId, immediate = false) { proof ->
                        val removed = fixtures.store.update(held = proof) { state ->
                            AuthoritativeStateUpdate(state.copy(games = state.games - roomId), checkNotNull(state.games[roomId]).matchId)
                        }
                        order += "cleanup"
                        fixtures.presentationPublisher.clearRemovedMatch(roomId, removed)
                    }
                }
                assertTrue(queued.isActive, "The cleanup waits for the opening")
                cleanup = queued
            }
        }

        assertEquals(Outcome.Success(roomId), fixtures.useCase(roomId, hostId))
        checkNotNull(cleanup).join()

        assertEquals(listOf("publishGameStarted", "publishWallStructure", "publishOpeningRolls", "publishInitialDeal", "cleanup"), order)
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertEquals(1, fixtures.presentationPublisher.getRemovedMatchClears(roomId).size)
    }

    /** 驗證開局的牌、桌上物件與局況都由初次發牌呈現，不另外送出桌況步驟。 */
    @Test
    fun `test start game presents the opening through the initial deal`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(roomId).isEmpty())
    }

    /** 第一次開局的預約與每一項開局呈現都帶提交的對局的場次。 */
    @Test
    fun `the opening reserves and presents the committed match`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val matchId = checkNotNull(fixtures.gameRepo.getGame(roomId)).matchId
        val presented = fixtures.presentationPublisher.getPresentedMatches(roomId)
        assertEquals(
            expected = listOf("reserveOpening", "publishGameStarted", "publishWallStructure", "publishOpeningRolls", "publishInitialDeal"),
            actual = presented.map { it.operation },
        )
        assertTrue(presented.all { it.matchId == matchId })
    }

    /** 呼叫端指定的場次識別碼就是預約與建立的對局的場次。 */
    @Test
    fun `a given match id names the reservation and the created game`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        val matchId = Uuid.random()

        fixtures.useCase(roomId, hostId, matchId = matchId)

        assertEquals(matchId, fixtures.gameRepo.getGame(roomId)?.matchId)
        val presented = fixtures.presentationPublisher.getPresentedMatches(roomId)
        assertEquals(matchId, presented.single { it.operation == "reserveOpening" }.matchId)
        assertTrue(presented.all { it.matchId == matchId })
    }

    /** 入座與牌牆以下的開局呈現都帶提交的開局世代與開局的局。 */
    @Test
    fun `the seating carries the committed opening generation`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val game = checkNotNull(fixtures.gameRepo.getGame(roomId))
        val openings = fixtures.presentationPublisher.getPresentedOpenings(roomId)
        assertEquals("publishGameStarted", openings.first().operation)
        assertEquals(setOf(game.openingGeneration), openings.mapTo(mutableSetOf()) { it.openingGeneration })
        val serial = game.tableState.roundSerial
        assertEquals(
            expected = listOf("publishGameStarted", "publishWallStructure", "publishOpeningRolls", "publishInitialDeal").map { it to serial },
            actual = openings.filter { it.operation != "publishTableSteps" }.map { it.operation to it.roundSerial },
        )
        assertEquals(serial, fixtures.presentationPublisher.getPublishedWallStructureContext(roomId)?.roundSerial)
    }

    /** 規則不砌實體牌牆時，仍在入座之後發布沒有牌牆的牌牆步驟。 */
    @Test
    fun `a wallless opening still publishes its wall step after the seating`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom(GameConfig(RiichiRuleConfig(buildsWall = false))))

        fixtures.useCase(roomId, hostId)

        val operations = fixtures.presentationPublisher.getPresentedOpenings(roomId).map { it.operation }
        assertEquals(listOf("publishGameStarted", "publishWallStructure"), operations.take(2))
        assertNull(fixtures.presentationPublisher.getPublishedWallStructure(roomId))
        assertEquals(emptySet(), assertNotNull(fixtures.presentationPublisher.getPublishedWallStructureContext(roomId)).reservedWallTileIds)
    }

    /** 驗證開局發布完整 136 張初始布局，而不是已排除發牌張的目前牌牆布局。 */
    @Test
    fun `test start game publishes complete initial physical wall layout`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val tableState = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        val layout = assertNotNull(fixtures.presentationPublisher.getPublishedWallStructure(roomId))
        val assemblyStructure = assertNotNull(fixtures.presentationPublisher.getPublishedWallAssemblyStructure(roomId))
        assertEquals(136, layout.placements.size)
        assertEquals(layout.placements.keys, assemblyStructure.keys)
        val dealtTileIds = tableState.players.flatMap { player -> player.hand.tiles }.mapTo(mutableSetOf()) { it.id }
        assertTrue(layout.placements.keys.containsAll(dealtTileIds))
    }

    /**
     * 驗證開局呈現初次發牌動畫時，每個座位都帶上完整的最終手牌，且批次大小依日麻規則模組固定為
     * `[4, 4, 4, 1]`（總和等於 13 張初始手牌）——確認 [StartGameUseCase] 真的呼叫
     * `publishInitialDeal`（而不是用一般的 `publishTableSteps` 呈現開局手牌）。
     */
    @Test
    fun `test start game publishes initial deal animation with batched hands`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        val tableState = assertNotNull(fixtures.gameRepo.getTableState(roomId))
        val dealAnimation = assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertEquals(listOf(4, 4, 4, 1), dealAnimation.dealBatchSizes)
        assertEquals(tableState.players.size, dealAnimation.handTileIdsBySeatIndex.size)
        tableState.players.forEachIndexed { seatIndex, player ->
            assertEquals(player.hand.tiles.map { it.id }, dealAnimation.handTileIdsBySeatIndex[seatIndex])
        }
    }

    /**
     * 驗證房間不存在時回傳 [RoomError.RoomNotFound]。
     */
    @Test
    fun `test start game fails when room not found`() = runTest {
        val fixtures = Fixtures()

        val result = fixtures.useCase(roomId, hostId)

        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.RoomNotFound(roomId), result.error)
    }

    /**
     * 驗證非房主發起開局時回傳 [RoomError.NotHost]。
     */
    @Test
    fun `test start game fails when operator is not host`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())
        val impostor = Uuid.random()

        val result = fixtures.useCase(roomId, impostor)

        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.NotHost(impostor), result.error)
        assertNotNull(fixtures.roomRepo.getRoom(roomId), "Room should not be consumed on a failed start attempt.")
    }

    /**
     * 驗證房間尚未準備好（仍有玩家未準備）時回傳 [RoomError.RoomNotReadyToStart]。
     */
    @Test
    fun `test start game fails when room not ready to start`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom().copy(readyPlayerIds = emptyList()))

        val result = fixtures.useCase(roomId, hostId)

        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.RoomNotReadyToStart(roomId), result.error)
    }

    /**
     * 驗證人數不在規則允許區間內時回傳 [RoomError.RoomPlayerCountInvalid]，而不是與「還有人未準備」
     * 混用同一個錯誤——即使所有目前在場的玩家都已經準備好，人數不足時仍然不能開局。
     */
    @Test
    fun `test start game fails when player count invalid`() = runTest {
        val fixtures = Fixtures()
        val understaffedRoom = readyRoom().let { room ->
            val remainingGuest = guestIds.first()
            room.copy(playerIds = listOf(hostId, remainingGuest), readyPlayerIds = listOf(remainingGuest))
        }
        fixtures.roomRepo.setRoom(understaffedRoom)

        val result = fixtures.useCase(roomId, hostId)

        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.RoomPlayerCountInvalid(roomId), result.error)
    }

    /**
     * 驗證開局成功後，同一房間 id 再次嘗試開局會因為 Room 已被移除而回傳 RoomNotFound，
     * 而非重複初始化出另一場對局。
     */
    @Test
    fun `test starting game twice does not reinitialize the game`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        val firstResult = fixtures.useCase(roomId, hostId)
        assertTrue(firstResult is Outcome.Success)
        val firstTableState = fixtures.gameRepo.getTableState(roomId)

        val secondResult = fixtures.useCase(roomId, hostId)

        assertTrue(secondResult is Outcome.Error)
        assertEquals(RoomError.RoomNotFound(roomId), secondResult.error)
        assertEquals(firstTableState, fixtures.gameRepo.getTableState(roomId), "The existing game should be untouched.")
    }

    /** 指定座位順序時照順序入座，不再隨機排座。預檢與直接開局都一樣。 */
    @Test
    fun `specified seat order is used instead of a random one`() = runTest {
        val room = readyRoom()
        val seatOrder = room.playerIds.reversed()
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(room)
        assertTrue(fixtures.useCase(roomId = roomId, operatorId = hostId, seatOrder = seatOrder) is Outcome.Success)
        assertEquals(seatOrder, assertNotNull(fixtures.gameRepo.getTableState(roomId)).players.map { it.id })
        val prepared = fixtures.useCase.prepare(room = room, operatorId = hostId, seatOrder = seatOrder)
        assertEquals(seatOrder, (prepared as Outcome.Success).value.initializationResult.tableState.players.map { it.id })
    }

    /** 指定的座位順序和房間成員不符時拒絕開局，房間保持原樣。 */
    @Test
    fun `seat order that does not match the room is rejected`() = runTest {
        val room = readyRoom()
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(room)
        val outsider = room.playerIds.drop(1) + Uuid.random()
        val result = fixtures.useCase(roomId = roomId, operatorId = hostId, seatOrder = outsider)
        assertEquals(RoomError.RoomLayoutConflict(roomId), (result as Outcome.Error).error)
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        val duplicated = room.playerIds.dropLast(1) + room.playerIds.first()
        val prepared = fixtures.useCase.prepare(room = room, operatorId = hostId, seatOrder = duplicated)
        assertEquals(RoomError.RoomLayoutConflict(roomId), (prepared as Outcome.Error).error)
    }

    /** 預檢後名冊或設定已變更時，不產生牌局或開局歷史。 */
    @Test
    fun `changed room after preflight cannot start a game`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val expected = readyRoom()
        val changed = expected.copy(readyPlayerIds = emptyList())
        fixtures.roomRepo.setRoom(changed)
        val result = fixtures.useCase(roomId, hostId, expected)
        assertEquals(RoomError.RoomLayoutConflict(roomId), (result as Outcome.Error).error)
        assertEquals(changed, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
    }

    /** 預檢不提交，正式提交使用同一份排位與發牌結果，不重新初始化。 */
    @Test
    fun `prepared start commits the exact prepared state without early side effects`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        val prepared = assertIs<Outcome.Success<PreparedGameStart>>(fixtures.useCase.prepare(room, hostId)).value
        assertEquals(room, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
        assertIs<Outcome.Success<Uuid>>(fixtures.useCase(roomId, hostId, room, preparedStart = prepared))
        assertSame(prepared.initializationResult.tableState, fixtures.gameRepo.getTableState(roomId))
    }

    /** 準備之後才切換的理牌偏好在提交時生效（啟用與停用兩個方向）；發牌順序與座位維持準備時的。 */
    @Test
    fun `prepared start organizes hands by the preference at commit`() = runTest {
        listOf(true, false).forEach { enabledAtCommit ->
            val fixtures = Fixtures()
            val room = readyRoom()
            fixtures.roomRepo.setRoom(room)
            room.playerIds.forEach { fixtures.handSortPreferenceStore.set(it, !enabledAtCommit) }
            val prepared = assertIs<Outcome.Success<PreparedGameStart>>(fixtures.useCase.prepare(room, hostId)).value
            room.playerIds.forEach { fixtures.handSortPreferenceStore.set(it, enabledAtCommit) }

            assertIs<Outcome.Success<Uuid>>(fixtures.useCase(roomId, hostId, room, preparedStart = prepared))

            val adopted = assertNotNull(fixtures.gameRepo.getTableState(roomId))
            val tileOrder = fixtures.moduleRegistry.getModule(adopted.config).tileOrder
            val dealt = prepared.initializationResult.tableState
            assertEquals(dealt.players.map { it.id }, adopted.players.map { it.id }, "seats stay as prepared")
            adopted.players.zip(dealt.players).forEach { (player, dealtPlayer) ->
                val expected = if (enabledAtCommit) dealtPlayer.hand.organize(tileOrder).tiles else dealtPlayer.hand.tiles
                assertEquals(expected.map { it.id }, player.hand.tiles.map { it.id }, "enabledAtCommit=$enabledAtCommit")
            }
            val deal = assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
            assertEquals(prepared.dealOrderHandTileIdsBySeatIndex, deal.handTileIdsBySeatIndex, "the deal order stays as prepared")
            assertEquals(
                expected = adopted.players.withIndex().associate { (seat, player) -> seat to player.hand.tiles.map { it.id } },
                actual = deal.postFlipHandTileIdsBySeatIndex,
                message = "the deal ends in the adopted order",
            )
        }
    }

    /** 入座預檢後房間變動或操作者不是房主，都不能使用舊的正式排位。 */
    @Test
    fun `prepared start rejects stale rooms and unauthorized preparation`() = runTest {
        val fixtures = Fixtures()
        val room = readyRoom()
        fixtures.roomRepo.setRoom(room)
        assertIs<Outcome.Error<RoomError>>(fixtures.useCase.prepare(room, Uuid.random()))
        val prepared = assertIs<Outcome.Success<PreparedGameStart>>(fixtures.useCase.prepare(room, hostId)).value
        val changed = room.copy(playerIds = room.playerIds.reversed())
        fixtures.roomRepo.setRoom(changed)
        assertIs<Outcome.Error<RoomError>>(fixtures.useCase(roomId, hostId, preparedStart = prepared))
        assertEquals(changed, fixtures.roomRepo.getRoom(roomId))
        assertNull(fixtures.gameRepo.getGame(roomId))
    }
}
