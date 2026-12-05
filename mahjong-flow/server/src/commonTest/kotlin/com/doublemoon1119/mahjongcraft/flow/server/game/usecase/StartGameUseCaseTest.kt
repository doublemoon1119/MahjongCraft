package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.opening.RiichiWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.riichiDeclaration
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.riichiPotPoints
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.riichiWallProgress
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRollRequest
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningCompletion
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningContext
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningStep
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGameEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
 * 驗證開局的業務邏輯，包含房間驗證、桌況初始化、Room→Game 的識別碼搬家、
 * 快照同步與事件廣播行為。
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
     */
    private class Fixtures(
        val moduleRegistry: MahjongModuleRegistryImpl = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() },
        historyRecordingEnabled: Boolean = false,
        resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    ) {
        /** 同時保存測試房間與對局的權威狀態。 */
        val store = AuthoritativeStateStore(historyRecordingEnabled = historyRecordingEnabled)

        /** 測試用房間資料倉庫。 */
        val roomRepo = RoomRepositoryImpl(store)

        /** 測試用對局資料倉庫。 */
        val gameRepo = componentValidatedGameRepository(store)

        /** 記錄同步快照的倉庫。 */
        val snapshotRepo = FakeGameSnapshotRepository()

        /** 根據觀看政策同步玩家快照的元件。 */
        val snapshotSynchronizer = GameSnapshotSynchronizer(gameRepo, snapshotRepo, GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry))

        /** 測試用手牌排序偏好儲存。 */
        val handSortPreferenceStore = HandSortPreferenceStore()

        /** 記錄遊戲事件的發布替身。 */
        val eventPublisher = FakeGameEventPublisher()

        /** 記錄呈現要求的發布替身。 */
        val presentationPublisher = FakeGamePresentationPublisher()

        /** 受測開局用例。 */
        val useCase = StartGameUseCase(
            authoritativeStateStore = store,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = handSortPreferenceStore,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = resolverRegistry,
        )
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
        assertNull(fixtures.snapshotRepo.getSnapshot(roomId, hostId))
        assertTrue(fixtures.eventPublisher.getNotifiedActions(roomId, hostId, hostId).isEmpty())
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(roomId),
        )
    }

    /** 驗證第三方多輪程序的結果只計算一次，並由同一份記錄同步、呈現及保存牌譜。 */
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
        table.players.forEach { observer ->
            assertEquals(rolls, fixtures.snapshotRepo.getSnapshot(roomId, observer.id)?.openingDiceRolls)
            rolls.forEach { roll ->
                assertTrue(GameAction.DiceRolled(roll) in fixtures.eventPublisher.getNotifiedActions(roomId, observer.id, roll.playerId))
            }
        }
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
        assertTrue(fixtures.eventPublisher.getNotifiedActions(roomId, hostId, hostId).isEmpty())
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

    /** 開局的提交通知丟出嚴重錯誤時，快照同步、開局事件與發牌呈現仍完成，錯誤在收尾後才往外丟。 */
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

        assertFailsWith<StartFatalError> { fixtures.useCase(roomId, hostId) }

        (listOf(hostId) + guestIds).forEach { playerId ->
            assertNotNull(fixtures.snapshotRepo.getSnapshot(roomId, playerId), "Player $playerId should receive a game snapshot.")
            assertTrue(GameAction.GameStarted in fixtures.eventPublisher.getNotifiedActions(roomId, playerId, hostId))
        }
        assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(roomId))
        assertNotNull(fixtures.presentationPublisher.getPublishedGameStartedSeating(roomId))
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class StartFatalError : Error("start fatal error")

    /**
     * 驗證開局後每位玩家皆收到一份對局快照，且快照內容對應正確的對局 id。
     */
    @Test
    fun `test start game syncs snapshot to every player`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        (listOf(hostId) + guestIds).forEach { playerId ->
            val snapshot = fixtures.snapshotRepo.getSnapshot(roomId, playerId)
            assertNotNull(snapshot, "Player $playerId should receive a game snapshot.")
            assertEquals(roomId, snapshot.id)
        }
    }

    /**
     * 驗證開局後每位玩家皆收到 GameStarted 事件通知。
     */
    @Test
    fun `test start game notifies every player with GameStarted`() = runTest {
        val fixtures = Fixtures()
        fixtures.roomRepo.setRoom(readyRoom())

        fixtures.useCase(roomId, hostId)

        (listOf(hostId) + guestIds).forEach { playerId ->
            assertTrue(GameAction.GameStarted in fixtures.eventPublisher.getNotifiedActions(roomId, playerId, hostId))
        }
    }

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
            expected = listOf("reserveOpening", "publishWallStructure", "publishOpeningRolls", "publishInitialDeal", "publishGameStarted"),
            actual = presented.map { it.operation }.distinct(),
        )
        assertTrue(presented.all { it.matchId == matchId })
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
