package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.PostReactionRoundOutcomeResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證反應後特殊結果在交易內只解析一次詳情，牌譜與結算畫面共用同一份結果。 */
class ResolvePostReactionRoundOutcomeUseCaseTest {
    /** 和牌等價的特殊結果只解析一次詳情，牌譜記下的詳情與畫面相同。 */
    @Test
    fun `a win-equivalent outcome resolves its details once for history and presentation`() = runTest {
        var calls = 0
        val fixture = Fixture(
            details = {
                calls++
                listOf(DETAIL_FIELD)
            },
        )
        fixture.repository.setTableState(fixture.table)

        val result = assertNotNull((fixture.useCase(fixture.gameId) as Outcome.Success).value)

        assertEquals(1, calls)
        val settlement = assertNotNull(result.winSettlement)
        assertEquals(listOf(DETAIL_FIELD), settlement.winners.single().detailFields)
        assertFalse(settlement.detailsUnavailable)
        val draft = fixture.repository.historyDrafts.single { it.fact is HistoryFact.RuleEffectResolved }
        val fact = draft.fact as HistoryFact.RuleEffectResolved
        assertEquals(settlement.winners.map { it.playerId to it.detailFields }, fact.winDetails.map { it.playerId to it.detailFields })
        assertFalse(draft.extensionDataUnavailable)
    }

    /** 詳情解析失敗時特殊結果照常成立，牌譜與畫面都是空詳情並標記無法取得。 */
    @Test
    fun `a failed detail resolution keeps the outcome and flags the history`() = runTest {
        val fixture = Fixture(details = { error("test detail failure") })
        fixture.repository.setTableState(fixture.table)

        val result = assertNotNull((fixture.useCase(fixture.gameId) as Outcome.Success).value)

        val settlement = assertNotNull(result.winSettlement)
        assertTrue(settlement.detailsUnavailable)
        assertEquals(fixture.winnerId, settlement.winners.single().playerId)
        val draft = fixture.repository.historyDrafts.single { it.fact is HistoryFact.RuleEffectResolved }
        assertTrue(draft.extensionDataUnavailable)
        assertTrue((draft.fact as HistoryFact.RuleEffectResolved).winDetails.single().detailFields.isEmpty())
    }

    /** 套用後的分數超出 [Int] 範圍時，以規則錯誤中止，不寫回已溢位的分數。 */
    @Test
    fun `an outcome whose settled score overflows is a rule contract violation`() = runTest {
        val fixture = Fixture(
            details = { emptyList() },
            settle = { table, winnerId ->
                val gain = 12_000
                table.copy(players = table.players.map { if (it.id == winnerId) it.copy(score = it.score + gain) else it }) to
                    table.players.associate { it.id to if (it.id == winnerId) gain else 0 }
            },
        )
        fixture.repository.setTableState(
            state = fixture.table.copy(players = fixture.table.players.map { if (it.id == fixture.winnerId) it.copy(score = Int.MAX_VALUE - 1_000) else it }),
        )

        assertFailsWith<RuleContractViolationException> { fixture.useCase(fixture.gameId) }
        assertEquals(Int.MAX_VALUE - 1_000, fixture.repository.getGame(fixture.gameId)?.tableState?.players?.first { it.id == fixture.winnerId }?.score)
    }

    /** 宣告的分數變化與套用前後的分數不一致時，以規則錯誤中止。 */
    @Test
    fun `an outcome whose deltas disagree with its settled scores is a rule contract violation`() = runTest {
        val fixture = Fixture(
            details = { emptyList() },
            settle = { table, winnerId -> table to table.players.associate { it.id to if (it.id == winnerId) 1_000 else 0 } },
        )
        fixture.repository.setTableState(fixture.table)

        assertFailsWith<RuleContractViolationException> { fixture.useCase(fixture.gameId) }
    }

    /**
     * 只有一位贏家的和牌等價特殊結果與受測用例。
     *
     * @param details 特殊結果的詳情解析。
     * @param settle 由套用前桌況與贏家算出套用後桌況與宣告的分數變化。預設分數不變。
     */
    private class Fixture(
        details: () -> List<WinSettlementDetailField>,
        settle: (TableState, Uuid) -> Pair<TableState, Map<Uuid, Int>> = { table, _ -> table to table.players.associate { it.id to 0 } },
    ) {
        /** 保存對局與牌譜草稿的測試倉庫。 */
        val repository = FakeGameRepository()

        /** 已登記內建規則的模組註冊中心。 */
        private val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }

        /** 四人測試桌況。 */
        val table = FakeTableStateFactory.create(
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it) },
            config = RiichiRuleConfig(),
        )

        /** 受測對局。 */
        val gameId: Uuid = table.id

        /** 特殊結果的贏家。 */
        val winnerId: Uuid = table.players.first().id

        /** 受測用例。 */
        val useCase = ResolvePostReactionRoundOutcomeUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply {
                register(
                    resolver = object : PostReactionRoundOutcomeResolver {
                        override val id: String = "test:special_win"
                        override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI
                        override val priority: Int = 0

                        override fun resolve(tableState: TableState, ruleModule: MahjongRuleModule<*>): ResolvedRoundOutcome {
                            val (settledTableState, scoreDeltas) = settle(tableState, winnerId)
                            return ResolvedRoundOutcome(
                                id = "test:special_win",
                                settledTableState = settledTableState,
                                beneficiaryPlayerIds = setOf(winnerId),
                                scoreDeltas = scoreDeltas,
                                transitionDirective = RoundTransitionDirective.PassToNextSeat,
                                presentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
                            )
                        }
                    },
                )
                freeze()
            },
            snapshotSynchronizer = GameSnapshotSynchronizer(
                gameRepository = repository,
                snapshotRepository = FakeGameSnapshotRepository(),
                visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            ),
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                failurePolicy = ExtensionFailurePolicy.Default,
                failureReporter = WinSettlementDetailFailureReporter.NONE,
            ).apply {
                register(
                    definition = WinSettlementDetailResolverDefinition(
                        ruleModuleId = BuiltInRuleModuleIds.RIICHI,
                        resolver = object : WinSettlementDetailResolver {
                            override fun resolve(
                                state: TableState,
                                winnerId: Uuid,
                                responsiblePlayerId: Uuid?,
                                handValue: HandValueResult,
                                publicFace: (TileValue) -> TileFaceView,
                            ): List<WinSettlementDetailField> = emptyList()

                            override fun resolveSpecialOutcome(
                                state: TableState,
                                outcome: ResolvedRoundOutcome,
                                publicFace: (TileValue) -> TileFaceView,
                            ): List<WinSettlementDetailField> = details()
                        },
                    ),
                )
                freeze()
            },
        )
    }

    private companion object {
        /** 測試用的詳情欄位。 */
        val DETAIL_FIELD = WinSettlementDetailField("test:field", WinSettlementDetailValue.Entries(listOf(WinSettlementDetailEntry("test:entry"))))
    }
}
