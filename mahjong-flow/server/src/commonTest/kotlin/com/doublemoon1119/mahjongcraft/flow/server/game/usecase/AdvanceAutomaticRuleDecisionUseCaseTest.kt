package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRemoval
import com.doublemoon1119.mahjongcraft.flow.common.game.model.TileReplacementRound
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.service.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [AdvanceAutomaticRuleDecisionUseCase] 的呈現更新測試。 */
class AdvanceAutomaticRuleDecisionUseCaseTest {
    /** 驗證多個連續自動步驟只在最後狀態產生一次受影響玩家更新。 */
    @Test
    fun `automatic rule decision publishes only the final hand changes`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        val snapshotRepository = FakeGameSnapshotRepository()
        val presentationPublisher = FakeGamePresentationPublisher()
        val resolverRegistry = RuleDecisionResolverRegistry()
        val firstTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))
        val secondTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))
        val replacementTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val firstPlayerId = Uuid.random()
        val secondPlayerId = Uuid.random()
        val table = FakeTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(id = firstPlayerId, hand = Hand(tiles = listOf(firstTile))),
                FakeMahjongPlayerFactory.create(id = secondPlayerId, hand = Hand(tiles = listOf(secondTile))),
            ),
            config = RiichiRuleConfig(),
        )
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:auto-0",
                        stepIndex = 0,
                        inputSpecsByPlayerId = emptyMap(),
                    ),
                    timing = RuleDecisionTiming.WIN_CONTINUES,
                ),
            ),
        )
        val useCase = AdvanceAutomaticRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            snapshotSynchronizer = GameSnapshotSynchronizer(
                gameRepository = repository,
                snapshotRepository = snapshotRepository,
                visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            ),
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )
        resolverRegistry.register(MultiStepResolver(replacementTile))
        val open = checkNotNull(repository.getGame(table.id))
        val waiting = open.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 1L))
        repository.setGame(waiting)

        // 交易讀到正在等待續打的和牌呈現時不收斂，對局與呈現都不變。
        assertFalse(useCase(table.id))
        assertEquals(waiting, repository.getGame(table.id))
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())

        // 在另一場的預期場次範圍內不收斂：交易拒絕寫入。
        repository.setGame(open)
        assertFailsWith<MatchReplacedException> { withExpectedMatch(table.id, Uuid.random()) { useCase(table.id) } }
        assertEquals(open, repository.getGame(table.id))
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())

        assertTrue(withExpectedMatch(table.id, open.matchId) { useCase(table.id) })

        // 自動完成的多個選擇步驟在同一次呈現中依序送出，最後是提交的桌況。
        val batch = presentationPublisher.getPublishedTableStepBatches(table.id).single()
        val presented = batch.last().tableState
        assertEquals(listOf(secondTile.id), presented.players[0].hand.tiles.map { it.id })
        assertEquals(listOf(replacementTile.id), presented.players[1].hand.tiles.map { it.id })
        assertNull(presentationPublisher.getPublishedInitialDeal(table.id))
        assertEquals(
            expected = listOf(RuleDecisionTiming.WIN_CONTINUES, RuleDecisionTiming.WIN_CONTINUES),
            actual = repository.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.RuleDecisionAutomaticallyResolved>().map { it.timing },
        )
        // 步驟中的換牌結果緊接在該步驟之後記錄，不歸屬任何玩家的操作。
        val replacement = repository.historyDrafts[1]
        assertEquals(null, replacement.actorPlayerId)
        assertEquals(
            expected = HistoryFact.TileReplacementRoundResolved(
                timing = RuleDecisionTiming.WIN_CONTINUES,
                round = TileReplacementRound(round = 1, removals = listOf(TileReplacementRemoval(firstPlayerId, listOf(firstTile.id)))),
            ),
            actual = replacement.fact,
        )
        assertEquals(3, repository.historyDrafts.size)
    }

    /** 驗證沒有自動步驟時不會回報變更或發布牌張更新。 */
    @Test
    fun `no automatic rule decision step reports no change`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        val presentationPublisher = FakeGamePresentationPublisher()
        val resolverRegistry = RuleDecisionResolverRegistry().apply { register(NoStepResolver) }
        val table = FakeTableStateFactory.create(config = RiichiRuleConfig())
        repository.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                pendingRuleDecision = null,
            ),
        )
        val useCase = AdvanceAutomaticRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            snapshotSynchronizer = GameSnapshotSynchronizer(
                gameRepository = repository,
                snapshotRepository = FakeGameSnapshotRepository(),
                visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            ),
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        assertFalse(useCase(table.id))
        assertTrue(presentationPublisher.getPublishedTableStepBatches(table.id).isEmpty())
    }

    @Test
    fun `automatic step leading to player input requires timing configuration`() = runTest {
        val repository = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        val table = FakeTableStateFactory.create(config = RiichiRuleConfig())
        val game = Game(
            tableState = table,
            flowConfig = GameFlowConfig(),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:auto",
                    stepIndex = 0,
                    inputSpecsByPlayerId = emptyMap(),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
        )
        repository.setGame(game)
        val resolverRegistry = RuleDecisionResolverRegistry().apply { register(AutoThenPlayerResolver) }
        val useCase = AdvanceAutomaticRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            snapshotSynchronizer = GameSnapshotSynchronizer(
                gameRepository = repository,
                snapshotRepository = FakeGameSnapshotRepository(),
                visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            ),
            presentationPublisher = FakeGamePresentationPublisher(),
            winPresentationStager = RuleDecisionWinPresentationStager(WinPresentationHandoff(), WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE)),
            handSortPreferenceStore = HandSortPreferenceStore(),
        )

        assertFailsWith<RuleContractViolationException> { useCase(table.id) }
        assertEquals(game, repository.getGame(table.id))
    }

    /**
     * 測試用兩步自動規則選擇解析器。
     *
     * @property replacementTile 第一個步驟放入玩家手中的測試牌。
     */
    private class MultiStepResolver(private val replacementTile: IdentifiedTile) : RuleDecisionResolver {
        override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = if (decision.stepIndex == 0) {
            RuleDecisionResolution(
                tableState = tableState.copy(
                    players = tableState.players.mapIndexed { index, player ->
                        if (index == 0) player.copy(hand = Hand(tiles = listOf(replacementTile))) else player
                    },
                ),
                nextStep = RuleDecisionStep(
                    stepId = "test:auto-1",
                    stepIndex = 1,
                    inputSpecsByPlayerId = emptyMap(),
                ),
                replacementRounds = listOf(
                    element = TileReplacementRound(
                        round = 1,
                        removals = listOf(TileReplacementRemoval(tableState.players[0].id, tableState.players[0].hand.tiles.map { it.id })),
                    ),
                ),
            )
        } else {
            val first = tableState.players[0].hand.tiles.single()
            val second = tableState.players[1].hand.tiles.single()
            RuleDecisionResolution(
                tableState = tableState.copy(
                    players = tableState.players.mapIndexed { index, player ->
                        player.copy(hand = Hand(tiles = listOf(if (index == 0) second else first)))
                    },
                ),
                nextStep = null,
            )
        }
    }

    /** 測試用無選擇步驟解析器。 */
    private object NoStepResolver : RuleDecisionResolver {
        override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

        override fun begin(
            timing: RuleDecisionTiming,
            tableState: TableState,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ) = RuleDecisionResolution(tableState, null)
    }

    /** 測試用解析器：自動步驟完成後要求玩家輸入。 */
    private object AutoThenPlayerResolver : RuleDecisionResolver {
        override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ) = RuleDecisionResolution(
            tableState = tableState,
            nextStep = RuleDecisionStep(
                stepId = "test:player",
                stepIndex = decision.stepIndex + 1,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            ),
        )
    }
}
