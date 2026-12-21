package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAsSingleWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [SubmitRuleDecisionUseCase] 的單元測試。 */
class SubmitRuleDecisionUseCaseTest {
    /** 測試對局中唯一玩家的識別碼。 */
    private val playerId = Uuid.random()

    /**
     * 最後一位參與者確認後，步驟由規則解析並結束。
     *
     * 以目前的遊戲為預期遊戲執行，確認命令只寫入這一局一次（AI 命令的條件式提交契約）。
     */
    @Test
    fun `the last confirmation resolves the step`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) }
        val presentationPublisher = FakeGamePresentationPublisher()
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolvers,
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            ),
        )

        val windowId = repository.openWindowId(table.id)
        val result = repository.runAsSingleWrite(table.id) { useCase(table.id, playerId, windowId, RuleDecisionSubmission.Confirmed) }

        assertIs<Outcome.Success<Unit>>(result)
        assertNull(repository.getGame(table.id)?.pendingRuleDecision)
        assertEquals(table, repository.getGame(table.id)?.tableState)
    }

    /**
     * 多人規則選擇尚未收齊時，正式提交不改變共同內容的來源：桌況維持同一個實例，場次、AI 名單、對局設定、本局結算摘要與
     * 整場是否結束也不變。提交者的選擇、剩餘保留時間與本局活動紀錄可以改變。
     */
    @Test
    fun `an incomplete submission changes only the pending decision`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val otherId = Uuid.random()
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) },
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId), FakeMahjongPlayerFactory.create(id = otherId)),
            config = RiichiRuleConfig(),
        )
        val before = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation, otherId to RuleDecisionInputSpec.Confirmation),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game = before)

        val windowId = repository.openWindowId(table.id)
        val result = repository.runAsSingleWrite(table.id) { useCase(table.id, playerId, windowId, RuleDecisionSubmission.Confirmed) }

        assertIs<Outcome.Success<Unit>>(result)
        val after = checkNotNull(repository.getGame(table.id))
        assertSame(before.tableState, after.tableState)
        assertEquals(
            expected = before.copy(pendingRuleDecision = after.pendingRuleDecision, decisionRevision = before.decisionRevision + 1L),
            actual = after.copy(remainingReserveByPlayerId = before.remainingReserveByPlayerId, roundActivity = before.roundActivity),
        )
        assertEquals(mapOf(playerId to RuleDecisionSubmission.Confirmed), after.pendingRuleDecision?.submissionsByPlayerId)
    }

    /** 規則讓提交提前生效時，每位玩家送出就寫入並呈現自己的部分，這段呈現不擋遊戲流程；收齊後從已生效的桌況接續處理。 */
    @Test
    fun `a submission that takes effect early changes the table before the window completes`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val otherId = Uuid.random()
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(EarlyEffectResolver) },
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId), FakeMahjongPlayerFactory.create(id = otherId)),
            config = RiichiRuleConfig(),
        )
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation, otherId to RuleDecisionInputSpec.Confirmation),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            ),
        )
        fun scores(state: TableState?) = checkNotNull(state).players.map { it.score - table.players.first { player -> player.id == it.id }.score }

        assertIs<Outcome.Success<Unit>>(useCase(table.id, playerId, repository.openWindowId(table.id), RuleDecisionSubmission.Confirmed))

        val early = checkNotNull(repository.getGame(table.id))
        assertEquals(listOf(SCORE_CHANGE, 0), scores(early.tableState), "Only the submitting player's part takes effect.")
        assertEquals(table.comboCount, early.tableState.comboCount)
        assertEquals(listOf(listOf(TableStep(early.tableState, emptyList()))), presentationPublisher.getPublishedTableStepBatches(table.id))
        assertEquals(presentationPublisher.getPublishedTableStepBatches(table.id), presentationPublisher.getPublishedConcurrentTableStepBatches(table.id), "The early effect does not hold up the game.")

        assertIs<Outcome.Success<Unit>>(useCase(table.id, otherId, repository.openWindowId(table.id), RuleDecisionSubmission.Confirmed))

        val resolved = checkNotNull(repository.getGame(table.id))
        assertEquals(listOf(SCORE_CHANGE, SCORE_CHANGE), scores(resolved.tableState), "The resolution continues from the early effects.")
        assertEquals(table.comboCount + 1, resolved.tableState.comboCount)
        val last = presentationPublisher.getPublishedTableStepBatches(table.id).last()
        assertEquals(listOf(listOf(SCORE_CHANGE, SCORE_CHANGE), listOf(SCORE_CHANGE, SCORE_CHANGE)), last.map { scores(it.tableState) })
        assertEquals(listOf(table.comboCount, table.comboCount + 1), last.map { it.tableState.comboCount })
        assertEquals(1, presentationPublisher.getPublishedConcurrentTableStepBatches(table.id).size, "The completing submission plays in order with the rest of the game.")
    }

    /** 以權威狀態走正式提交：未收齊時對局版本不變，最後一人提交、規則改變桌況後版本前進。 */
    @Test
    fun `the game revision stays until the collected decision changes the table`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val otherId = Uuid.random()
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(TableChangingResolver) },
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId), FakeMahjongPlayerFactory.create(id = otherId)),
            config = RiichiRuleConfig(),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation, otherId to RuleDecisionInputSpec.Confirmation),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val windowId = assertNotNull(game.pendingRuleDecision).id
        val initial = store.state.value.gameRevisions.getValue(game.id)

        assertIs<Outcome.Success<Unit>>(useCase(game.id, playerId, windowId, RuleDecisionSubmission.Confirmed))
        assertEquals(initial, store.state.value.gameRevisions.getValue(game.id), "An incomplete submission keeps the revision")

        assertIs<Outcome.Success<Unit>>(useCase(game.id, otherId, windowId, RuleDecisionSubmission.Confirmed))
        val resolved = assertNotNull(store.getGame(game.id))
        assertNull(resolved.pendingRuleDecision)
        assertEquals(table.comboCount + 1, resolved.tableState.comboCount)
        assertTrue(store.state.value.gameRevisions.getValue(game.id) > initial, "The collected decision that changes the table advances the revision")
    }

    /** 唯一的回答送出後規則以相同步驟重新開窗，桌況不變，權威對局的決策修訂仍前進，視窗也是新的。 */
    @Test
    fun `reopening the same step after the last answer advances the decision revision`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(SameStepResolver) },
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val table = FakeRiichiTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(id = playerId)), config = RiichiRuleConfig())
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(step = SameStepResolver.step(playerId), timing = RuleDecisionTiming.ROUND_START),
        )
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val before = assertNotNull(store.getGame(game.id))
        val windowId = assertNotNull(before.pendingRuleDecision).id

        assertIs<Outcome.Success<Unit>>(useCase(game.id, playerId, windowId, RuleDecisionSubmission.Confirmed))

        val after = assertNotNull(store.getGame(game.id))
        val reopened = assertNotNull(after.pendingRuleDecision)
        assertEquals(SameStepResolver.step(playerId).stepId, reopened.stepId)
        assertTrue(reopened.submissionsByPlayerId.isEmpty())
        assertNotEquals(windowId, reopened.id)
        assertSame(before.tableState, after.tableState)
        assertEquals(before.decisionRevision + 1L, after.decisionRevision)
    }

    /** 驗證兩位玩家完成換牌後才更新呈現，且只傳送交換後的牌張資料。 */
    @Test
    fun `completed tile exchange publishes updated hands only after all submissions`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val resolvers = RuleDecisionResolverRegistry().apply { register(TileExchangeResolver) }
        val firstTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))
        val secondTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))
        val firstPlayerId = Uuid.random()
        val secondPlayerId = Uuid.random()
        val firstPlayer = FakeMahjongPlayerFactory.create(
            id = firstPlayerId,
            hand = Hand(tiles = listOf(firstTile)),
        )
        val secondPlayer = FakeMahjongPlayerFactory.create(
            id = secondPlayerId,
            hand = Hand(tiles = listOf(secondTile)),
        )
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(firstPlayer, secondPlayer),
            config = RiichiRuleConfig(),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:exchange",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(
                        firstPlayerId to RuleDecisionInputSpec.TileSelection(setOf(firstTile.id), 1, 1),
                        secondPlayerId to RuleDecisionInputSpec.TileSelection(setOf(secondTile.id), 1, 1),
                    ),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game)
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolvers,
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        val firstResult = useCase(table.id, firstPlayerId, repository.openWindowId(table.id), RuleDecisionSubmission.Tiles(setOf(firstTile.id)))

        assertIs<Outcome.Success<Unit>>(firstResult)
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())
        assertEquals(1, repository.historyDrafts.size)

        val secondResult = useCase(table.id, secondPlayerId, repository.openWindowId(table.id), RuleDecisionSubmission.Tiles(setOf(secondTile.id)))

        assertIs<Outcome.Success<Unit>>(secondResult)
        assertEquals(2, repository.historyDrafts.size)
        assertEquals(
            expected = 1,
            actual = presentationPublisher.getPublishedTableStepBatches(table.id).size,
        )
        assertEquals(
            expected = secondTile.id,
            actual = presentationPublisher.getLastPresentedTableState(table.id)?.players?.get(0)?.hand?.tiles?.single()?.id,
        )
        assertEquals(
            expected = firstTile.id,
            actual = presentationPublisher.getLastPresentedTableState(table.id)?.players?.get(1)?.hand?.tiles?.single()?.id,
        )
        assertNull(presentationPublisher.getPublishedInitialDeal(table.id))
        val visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
        val firstObserverSnapshot = visibilityPolicy.snapshotFor(repository.getGame(table.id)!!, firstPlayerId)
        val secondObserverSnapshot = visibilityPolicy.snapshotFor(repository.getGame(table.id)!!, secondPlayerId)
        assertEquals(
            expected = listOf(secondTile.id),
            actual = firstObserverSnapshot.players.first { it.id == firstPlayerId }.hand.standingTiles.map { it.id },
        )
        assertTrue(
            actual = firstObserverSnapshot.players.first { it.id == secondPlayerId }.hand.standingTiles.all { it.tile == null },
        )
        assertEquals(
            expected = listOf(firstTile.id),
            actual = secondObserverSnapshot.players.first { it.id == secondPlayerId }.hand.standingTiles.map { it.id },
        )
        assertTrue(
            actual = secondObserverSnapshot.players.first { it.id == firstPlayerId }.hand.standingTiles.all { it.tile == null },
        )
        assertEquals(
            expected = listOf(secondTile.id),
            actual = repository.getGame(table.id)?.tableState?.players?.first { it.id == firstPlayerId }?.hand?.tiles?.map { it.id },
        )
        assertEquals(
            expected = listOf(firstTile.id),
            actual = repository.getGame(table.id)?.tableState?.players?.first { it.id == secondPlayerId }?.hand?.tiles?.map { it.id },
        )
    }

    /** 未收齊換牌提交時不應產生桌面牌張更新。 */
    @Test
    fun `incomplete tile exchange does not publish hand updates`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val resolver = RuleDecisionResolverRegistry().apply { register(TileExchangeResolver) }
        val firstTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))
        val secondTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))
        val firstPlayerId = Uuid.random()
        val secondPlayerId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(id = firstPlayerId, hand = Hand(tiles = listOf(firstTile))),
                FakeMahjongPlayerFactory.create(id = secondPlayerId, hand = Hand(tiles = listOf(secondTile))),
            ),
            config = RiichiRuleConfig(),
        )
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:exchange",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(
                            firstPlayerId to RuleDecisionInputSpec.TileSelection(setOf(firstTile.id), 1, 1),
                            secondPlayerId to RuleDecisionInputSpec.TileSelection(setOf(secondTile.id), 1, 1),
                        ),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            ),
        )
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolver,
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        val result = useCase(table.id, firstPlayerId, repository.openWindowId(table.id), RuleDecisionSubmission.Tiles(setOf(firstTile.id)))

        assertIs<Outcome.Success<Unit>>(result)
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())
        assertNull(presentationPublisher.getPublishedInitialDeal(table.id))
    }

    /** 無效的換牌提交應拒絕，且不改變桌況、歷史或呈現。 */
    @Test
    fun `invalid tile exchange submission has no side effects`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val firstPlayerId = Uuid.random()
        val firstTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(
                element = FakeMahjongPlayerFactory.create(id = firstPlayerId, hand = Hand(tiles = listOf(firstTile))),
            ),
            config = RiichiRuleConfig(),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:exchange",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(
                        pair = firstPlayerId to RuleDecisionInputSpec.TileSelection(setOf(firstTile.id), 1, 1),
                    ),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game)
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry(),
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        val invalidTileId = Uuid.random()

        val result = useCase(
            gameId = table.id,
            playerId = firstPlayerId,
            windowId = repository.openWindowId(table.id),
            submission = RuleDecisionSubmission.Tiles(setOf(invalidTileId)),
        )

        assertEquals(
            expected = Outcome.Error(GameError.InvalidRuleDecisionSubmission(table.id, firstPlayerId)),
            actual = result,
        )
        assertEquals(game, repository.getGame(table.id))
        assertTrue(repository.historyDrafts.isEmpty())
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())
        assertNull(presentationPublisher.getPublishedInitialDeal(table.id))
    }

    @Test
    fun `a submission without timing configuration aborts before writing`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game)
        val resolverRegistry = RuleDecisionResolverRegistry().apply { register(PlayerNextResolver) }
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        assertFailsWith<RuleContractViolationException> {
            useCase(table.id, playerId, repository.openWindowId(table.id), RuleDecisionSubmission.Confirmed)
        }
        assertEquals(game, repository.getGame(table.id))
    }

    @Test
    fun `an action-timed submission does not require separate rule timing`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:action-timed-confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                        timeSource = RuleDecisionTimeSource.ACTION_TIME,
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            ),
        )
        val resolverRegistry = RuleDecisionResolverRegistry().apply { register(ActionTimedCompletionResolver) }
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        val result = repository.runAsSingleWrite(table.id) {
            useCase(table.id, playerId, repository.openWindowId(table.id), RuleDecisionSubmission.Confirmed)
        }

        assertIs<Outcome.Success<Unit>>(result)
        assertNull(repository.getGame(table.id)?.pendingRuleDecision)
    }

    @Test
    fun `pending player rule decision with disabled policy aborts despite stale timing`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(redDoraCount = 0),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game)
        val resolverRegistry = RuleDecisionResolverRegistry().apply { register(PlayerNextResolver) }
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        assertFailsWith<RuleContractViolationException> {
            useCase(table.id, playerId, repository.openWindowId(table.id), RuleDecisionSubmission.Confirmed)
        }
        assertEquals(game, repository.getGame(table.id))
    }

    /** 驗證提交指名的視窗不是目前開著的那一個時，即使步驟相同也視為過期而拒絕，不改變對局。 */
    @Test
    fun `submission for an earlier window with the same step is rejected`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        val step = RuleDecisionStep(
            stepId = "test:confirm",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
        )
        val earlierWindow = PendingRuleDecision.open(step = step, timing = RuleDecisionTiming.ROUND_END)
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(step = step, timing = RuleDecisionTiming.ROUND_END),
        )
        repository.setGame(game)
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) },
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        val result = useCase(table.id, playerId, earlierWindow.id, RuleDecisionSubmission.Confirmed)

        assertEquals(Outcome.Error(GameError.RuleDecisionUnavailable(table.id, playerId)), result)
        assertEquals(game, repository.getGame(table.id))
    }

    /**
     * 對局不存在、不是參與者、規則沒有登記選擇流程，或規則不接受內容時都拒絕，不改變對局。
     */
    @Test
    fun `submissions that cannot apply are rejected without side effects`() = runTest {
        val repository = FakeGameRepository()
        val bystanderId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId), FakeMahjongPlayerFactory.create(id = bystanderId, initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(),
        )
        val window = PendingRuleDecision.open(
            step = RuleDecisionStep(stepId = "test:confirm", stepIndex = 0, inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation)),
            timing = RuleDecisionTiming.ROUND_START,
        )
        val game = Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), pendingRuleDecision = window)
        repository.setGame(game)
        val accepting = useCase(repository, ConfirmationResolver)
        val missingGameId = Uuid.random()

        assertEquals(
            expected = Outcome.Error(GameError.GameNotFound(missingGameId)),
            actual = accepting(missingGameId, playerId, window.id, RuleDecisionSubmission.Confirmed),
        )
        assertEquals(
            expected = Outcome.Error(GameError.RuleDecisionUnavailable(table.id, bystanderId)),
            actual = accepting(table.id, bystanderId, window.id, RuleDecisionSubmission.Confirmed),
        )
        listOf(useCase(repository, resolver = null), useCase(repository, RefusingResolver)).forEach { refusing ->
            assertEquals(
                expected = Outcome.Error(GameError.InvalidRuleDecisionSubmission(table.id, playerId)),
                actual = refusing(table.id, playerId, window.id, RuleDecisionSubmission.Confirmed),
            )
        }
        assertEquals(game, repository.getGame(table.id))
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /**
     * 建立只登記 [resolver] 的提交流程。
     *
     * @param repository 對局來源。
     * @param resolver 日麻的規則選擇流程；null 表示沒有登記。
     * @return 提交流程。
     */
    private fun useCase(repository: FakeGameRepository, resolver: RuleDecisionResolver?): SubmitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
        gameRepository = repository,
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        resolverRegistry = RuleDecisionResolverRegistry().apply { resolver?.let(::register) },
        presentationPublisher = FakeGamePresentationPublisher(),
        winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
        handSortPreferenceStore = HandSortPreferenceStore(),
    )

    /** 測試用解析器：不接受任何內容。 */
    private object RefusingResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun accepts(
            tableState: TableState,
            decision: PendingRuleDecision,
            playerId: Uuid,
            submission: RuleDecisionSubmission,
            ruleModule: MahjongRuleModule<*>,
        ): Boolean = false

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = error("A refused submission must not resolve the step")
    }

    /** 本局結算後的選擇改變分數時，當場以契約錯誤中止，不改變對局。 */
    @Test
    fun `a round end decision that changes scores is rejected`() = runTest {
        val (repository, useCase, game) = scoreChangingFixture(RuleDecisionTiming.ROUND_END)

        assertFailsWith<RuleContractViolationException> {
            useCase(game.id, playerId, assertNotNull(game.pendingRuleDecision).id, RuleDecisionSubmission.Confirmed)
        }
        assertEquals(game, repository.getGame(game.id))
    }

    /** 結算前的選擇可以改變分數。 */
    @Test
    fun `a decision before the settlement may change scores`() = runTest {
        val (repository, useCase, game) = scoreChangingFixture(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)

        assertIs<Outcome.Success<Unit>>(useCase(game.id, playerId, assertNotNull(game.pendingRuleDecision).id, RuleDecisionSubmission.Confirmed))

        val player = assertNotNull(repository.getGame(game.id)).tableState.players.single()
        assertEquals(game.tableState.players.single().score + SCORE_CHANGE, player.score)
        val submitted = assertIs<HistoryFact.RuleDecisionSubmitted>(repository.historyDrafts.single().fact)
        assertEquals(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, submitted.timing)
    }

    /** 玩家選了代表跳過的選項時，牌譜記錄為跳過。選其他選項則不是。 */
    @Test
    fun `the history records whether the player chose the pass option`() = runTest {
        val spec = RuleDecisionInputSpec.SingleChoice(optionIds = listOf("test:accept", "test:pass"), passOptionId = "test:pass")
        listOf("test:pass" to true, "test:accept" to false).forEach { (optionId, passed) ->
            val (repository, useCase, game) = scoreChangingFixture(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, spec)

            assertIs<Outcome.Success<Unit>>(useCase(game.id, playerId, assertNotNull(game.pendingRuleDecision).id, RuleDecisionSubmission.Choice(optionId)))

            val submitted = assertIs<HistoryFact.RuleDecisionSubmitted>(repository.historyDrafts.single().fact)
            assertEquals(passed, submitted.passed, optionId)
        }
    }

    /**
     * 建立在 [timing] 開著選擇視窗、提交後會改變分數的對局。
     *
     * @param timing 視窗開啟的時間點。
     * @param inputSpec 玩家在視窗中的輸入規格。
     * @return 保存對局的 repository、受測用例與開窗後的對局。
     */
    private fun scoreChangingFixture(
        timing: RuleDecisionTiming,
        inputSpec: RuleDecisionInputSpec = RuleDecisionInputSpec.Confirmation,
    ): Triple<FakeGameRepository, SubmitRuleDecisionUseCase, Game> {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = mapOf(playerId to inputSpec),
                ),
                timing = timing,
            ),
        )
        repository.setGame(game)
        val useCase = SubmitRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = RuleDecisionResolverRegistry().apply { register(ScoreChangingResolver) },
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        return Triple(repository, useCase, game)
    }

    /** 測試用解析器：確認完成後替每位玩家加上 [SCORE_CHANGE] 分。 */
    private object ScoreChangingResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(
            tableState = tableState.copy(players = tableState.players.map { it.copy(score = it.score + SCORE_CHANGE) }),
            nextStep = null,
        )
    }

    /** 測試常數。 */
    private companion object {
        /** [ScoreChangingResolver] 替每位玩家加上的分數。 */
        const val SCORE_CHANGE = 1000
    }

    /** 測試用解析器：每位玩家確認時先替自己加上 [SCORE_CHANGE] 分，收齊後把本場數加一。 */
    private object EarlyEffectResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun applySubmission(
            tableState: TableState,
            decision: PendingRuleDecision,
            playerId: Uuid,
            submission: RuleDecisionSubmission,
            ruleModule: MahjongRuleModule<*>,
        ): TableState = tableState.copy(players = tableState.players.map { if (it.id == playerId) it.copy(score = it.score + SCORE_CHANGE) else it })

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState.copy(comboCount = tableState.comboCount + 1), nextStep = null)
    }

    /** 收齊確認後把本場數加一，代表規則選擇改變了桌況。 */
    private object TableChangingResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState.copy(comboCount = tableState.comboCount + 1), nextStep = null)
    }

    /** 測試用解析器：確認完成後以相同步驟重新開窗，不改變桌況。 */
    private object SameStepResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = step(decision.participantPlayerIds.single()))

        /**
         * 只需要 [playerId] 確認的步驟。
         *
         * @param playerId 參與的玩家。
         * @return 每次都相同的步驟。
         */
        fun step(playerId: Uuid): RuleDecisionStep = RuleDecisionStep(
            stepId = "test:again",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
        )
    }

    /** 測試用解析器：不建立步驟，並在確認完成後結束選擇流程。 */
    private object ConfirmationResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /** 測試用解析器：確認完成後要求下一個玩家步驟。 */
    private object PlayerNextResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig? = if ((ruleConfig as? RiichiRuleConfig)?.redDoraCount == 3) RuleDecisionConfig(30.seconds) else null

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(
            tableState = tableState,
            nextStep = RuleDecisionStep(
                stepId = "test:next",
                stepIndex = decision.stepIndex + 1,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            ),
        )
    }

    /** 測試用解析器：使用一般行動時間的選擇完成後直接關閉視窗。 */
    private object ActionTimedCompletionResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /** 測試用換牌解析器，完成後交換兩位玩家各提交的一張牌。 */
    private object TileExchangeResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution {
            val players = tableState.players.map { player ->
                val submittedId = decision.submissionsByPlayerId.getValue(player.id)
                    .let { it as RuleDecisionSubmission.Tiles }
                    .tileIds
                    .single()
                player.copy(hand = player.hand.copy(tiles = player.hand.tiles.filterNot { it.id == submittedId }))
            }
            val submittedTiles = tableState.players
                .map { player -> decision.submissionsByPlayerId.getValue(player.id) }
                .map { (it as RuleDecisionSubmission.Tiles).tileIds.single() }
                .map { id -> tableState.players.flatMap { it.hand.standingTiles }.first { it.id == id } }
            val exchangedPlayers = players.mapIndexed { index, player ->
                player.copy(hand = player.hand.addTile(submittedTiles[(index + 1) % submittedTiles.size]))
            }
            return RuleDecisionResolution(tableState.copy(players = exchangedPlayers), nextStep = null)
        }
    }

    /**
     * 讀出目前開著的規則選擇視窗身分。
     *
     * @param gameId 對局識別碼。
     * @return 開著的視窗身分。
     */
    private suspend fun FakeGameRepository.openWindowId(gameId: Uuid): Uuid = assertNotNull(getGame(gameId)?.pendingRuleDecision).id
}
