package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.PostReactionRoundOutcomeResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RankablePlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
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

        val result = assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Applied>(fixture.resolve())

        assertEquals(1, calls)
        val settlement = assertNotNull(result.winSettlement)
        assertEquals(listOf(DETAIL_FIELD), settlement.winners.single().detailFields)
        assertFalse(settlement.detailsUnavailable)
        val draft = fixture.historyDrafts.single { it.fact is HistoryFact.RuleEffectResolved }
        val fact = draft.fact as HistoryFact.RuleEffectResolved
        assertEquals(settlement.winners.map { it.playerId to it.detailFields }, fact.winDetails.map { it.playerId to it.detailFields })
        assertFalse(draft.extensionDataUnavailable)
    }

    /**
     * 特殊結果直接結束本局時保留規則給的結束方式，同筆寫入摘要與本局結算後的待完成流程。正式與測試 repository 結果相同。
     * 分類與結束方式矛盾或和牌的贏家不是受益人時拒絕。
     */
    @Test
    fun `an outcome may end the round itself`() = runTest {
        val abortive = RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)
        val exhaustive = RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet())
        val accepted = listOf(
            RoundOutcomePresentationClassification.EXHAUSTIVE_DRAW_EQUIVALENT to { _: Uuid -> abortive },
            RoundOutcomePresentationClassification.EXHAUSTIVE_DRAW_EQUIVALENT to { _: Uuid -> exhaustive },
            RoundOutcomePresentationClassification.WIN_EQUIVALENT to { _: Uuid -> abortive },
            RoundOutcomePresentationClassification.WIN_EQUIVALENT to { _: Uuid -> exhaustive },
            RoundOutcomePresentationClassification.WIN_EQUIVALENT to { winnerId: Uuid -> RoundConclusion.Win(setOf(winnerId)) },
        )
        val rejected = listOf(
            RoundOutcomePresentationClassification.EXHAUSTIVE_DRAW_EQUIVALENT to { winnerId: Uuid -> RoundConclusion.Win(setOf(winnerId)) },
            RoundOutcomePresentationClassification.WIN_EQUIVALENT to { _: Uuid -> RoundConclusion.Win(setOf(Uuid.random())) },
        )
        repositories().forEach { repository ->
            accepted.forEach { (classification, conclusion) ->
                var ended: RoundConclusion? = null
                val fixture = Fixture(
                    details = { emptyList() },
                    settle = { table, winnerId ->
                        ended = conclusion(winnerId)
                        table.copy(turnPhase = TurnPhase.RoundOver(conclusion(winnerId))) to table.players.associate { it.id to 0 }
                    },
                    classification = classification,
                    repository = repository(),
                )
                fixture.repository.setTableState(fixture.table)

                assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Applied>(fixture.resolve(), "$classification")
                val game = assertNotNull(fixture.repository.getGame(fixture.gameId))
                assertEquals(TurnPhase.RoundOver(checkNotNull(ended)), game.tableState.turnPhase)
                assertIs<PendingGameTransition.BeginRoundEndDecision>(game.pendingTransition)
            }
            rejected.forEach { (classification, conclusion) ->
                val fixture = Fixture(
                    details = { emptyList() },
                    settle = { table, winnerId -> table.copy(turnPhase = TurnPhase.RoundOver(conclusion(winnerId))) to table.players.associate { it.id to 0 } },
                    classification = classification,
                    repository = repository(),
                )
                fixture.repository.setTableState(fixture.table)
                val exhaustedWall = fixture.recordExhaustedWall()
                val seeded = fixture.repository.getGame(fixture.gameId)

                assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Aborted>(fixture.useCase(exhaustedWall), "$classification")
                assertEquals(seeded, fixture.repository.getGame(fixture.gameId))
            }
        }
    }

    /**
     * 受測的 repository：測試用與使用真實權威儲存區的正式實作。
     *
     * @return 建立 repository 的函式。
     */
    private fun repositories(): List<() -> GameRepository> = listOf(
        { FakeGameRepository() },
        { componentValidatedGameRepository(AuthoritativeStateStore(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry) },
    )

    /** 詳情解析失敗時特殊結果照常成立，牌譜與畫面都是空詳情並標記無法取得。 */
    @Test
    fun `a failed detail resolution keeps the outcome and flags the history`() = runTest {
        val fixture = Fixture(details = { error("test detail failure") })
        fixture.repository.setTableState(fixture.table)

        val result = assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Applied>(fixture.resolve())

        val settlement = assertNotNull(result.winSettlement)
        assertTrue(settlement.detailsUnavailable)
        assertEquals(fixture.winnerId, settlement.winners.single().playerId)
        val draft = fixture.historyDrafts.single { it.fact is HistoryFact.RuleEffectResolved }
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

        assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Aborted>(fixture.resolve())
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

        assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Aborted>(fixture.resolve())
    }

    /** 對局已不掛著同一次牌山已摸完，或已有開著的規則選擇、本局已結束時，不詢問規則也不寫入。 */
    @Test
    fun `a game no longer holding the exhausted wall is not resolved`() = runTest {
        val repository = FakeGameRepository()
        val fixture = Fixture(details = { emptyList() }, repository = repository)
        repository.setTableState(fixture.table)
        val exhaustedWall = fixture.recordExhaustedWall()
        val current = checkNotNull(repository.peekGame(fixture.gameId))
        val changed = listOf(
            current.copy(openingGeneration = current.openingGeneration + 1),
            current.copy(matchId = Uuid.random()),
            current.copy(pendingTransition = null),
            current.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(exhaustedWall.instance + 1)),
            current.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
            current.copy(
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(stepId = "test:window", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
                    timing = RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW,
                ),
            ),
            current.copy(tableState = current.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal, emptySet())))),
        )
        changed.forEach { game ->
            repository.setGame(game)

            assertEquals(ResolvePostReactionRoundOutcomeUseCase.Result.Stale, fixture.useCase(exhaustedWall), "$game")
            assertEquals(game, repository.peekGame(fixture.gameId))
        }
        assertEquals(0, fixture.resolverCalls)
        assertTrue(fixture.aborts.isEmpty())
        assertTrue(fixture.historyDrafts.isEmpty())
    }

    /** 以同樣內容重新載入之後，載入前發出的憑據即使對局仍掛著同一次牌山已摸完也不判定：不詢問規則、不寫入；新載入的憑據照常判定。 */
    @Test
    fun `a credential from before a reload is not resolved`() = runTest {
        val repository = FakeGameRepository()
        val fixture = Fixture(details = { emptyList() }, repository = repository)
        repository.setTableState(fixture.table)
        val exhaustedWall = fixture.recordExhaustedWall()
        val recorded = checkNotNull(repository.peekGame(fixture.gameId))
        repository.reload()

        assertEquals(ResolvePostReactionRoundOutcomeUseCase.Result.Stale, fixture.useCase(exhaustedWall))

        assertEquals(recorded, repository.peekGame(fixture.gameId))
        assertEquals(0, fixture.resolverCalls)
        assertIs<ResolvePostReactionRoundOutcomeUseCase.Result.Applied>(fixture.useCase(exhaustedWall.copy(loadGeneration = repository.loadGeneration())))
    }

    /** 規則丟出可隔離的失敗時，以交易讀到的對局中止這一場；中止未被採用時視為過期。 */
    @Test
    fun `a resolver failure aborts with the game the transaction read`() = runTest {
        listOf(true, false).forEach { adopted ->
            val fixture = Fixture(details = { emptyList() }, settle = { _, _ -> error("test resolver failure") }, abortAdopted = adopted)
            fixture.repository.setTableState(fixture.table)
            val exhaustedWall = fixture.recordExhaustedWall()
            val seeded = checkNotNull(fixture.repository.getGame(fixture.gameId))

            val result = fixture.useCase(exhaustedWall)

            val expected = if (adopted) {
                ResolvePostReactionRoundOutcomeUseCase.Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED)
            } else {
                ResolvePostReactionRoundOutcomeUseCase.Result.Stale
            }
            assertEquals(expected, result)
            assertEquals(listOf(seeded to GameAbortReasonIds.RULE_EXECUTION_FAILED), fixture.aborts)
            assertEquals(seeded, fixture.repository.getGame(fixture.gameId))
        }
    }

    /** 規則換了局序、換了場地，或無法建立結果（例如漏報玩家的分數變化）時，以規則錯誤中止且不寫入。 */
    @Test
    fun `an outcome that leaves the round or omits a player is aborted`() = runTest {
        val settles = listOf<(TableState, Uuid) -> Pair<TableState, Map<Uuid, Int>>>(
            { table, _ -> table.copy(roundSerial = table.roundSerial + 1) to table.players.associate { it.id to 0 } },
            { table, _ -> table.copy(id = Uuid.random()) to table.players.associate { it.id to 0 } },
            { table, winnerId -> table to table.players.filter { it.id != winnerId }.associate { it.id to 0 } },
        )
        settles.forEach { settle ->
            val fixture = Fixture(details = { emptyList() }, settle = settle)
            fixture.repository.setTableState(fixture.table)
            val exhaustedWall = fixture.recordExhaustedWall()
            val seeded = checkNotNull(fixture.repository.getGame(fixture.gameId))

            assertEquals(ResolvePostReactionRoundOutcomeUseCase.Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), fixture.useCase(exhaustedWall))
            assertEquals(seeded, fixture.repository.getGame(fixture.gameId))
        }
    }

    /** 和牌等價特殊結果的呈現由規則排名，排名失敗同樣以交易讀到的對局中止且不寫入。 */
    @Test
    fun `a failing presentation ranking aborts with the game the transaction read`() = runTest {
        val fixture = Fixture(
            details = { emptyList() },
            moduleRegistry = MahjongModuleRegistryImpl().apply {
                register(
                    definition = MahjongModuleDefinition(RiichiRuleConfig::class, RiichiRuleModuleIds.RIICHI) { config, id ->
                        FailingRankingRuleModule(RiichiRuleModule(id, config))
                    },
                )
            },
        )
        fixture.repository.setTableState(fixture.table)
        val exhaustedWall = fixture.recordExhaustedWall()
        val seeded = checkNotNull(fixture.repository.getGame(fixture.gameId))

        val result = fixture.useCase(exhaustedWall)

        assertEquals(ResolvePostReactionRoundOutcomeUseCase.Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result)
        assertEquals(1, fixture.resolverCalls)
        assertEquals(listOf(seeded to GameAbortReasonIds.RULE_EXECUTION_FAILED), fixture.aborts)
        assertEquals(seeded, fixture.repository.getGame(fixture.gameId))
    }

    /**
     * 只有一位贏家的和牌等價特殊結果與受測用例。
     *
     * @param details 特殊結果的詳情解析。
     * @param settle 由套用前桌況與贏家算出套用後桌況與宣告的分數變化。預設分數不變。
     * @param classification 特殊結果的呈現分類。
     * @param abortAdopted 中止是否被採用。
     * @param moduleRegistry 提供規則模組的註冊中心。預設登記內建規則。
     * @property repository 保存對局的倉庫。預設是保存牌譜草稿的測試倉庫。
     */
    private class Fixture(
        details: () -> List<WinSettlementDetailField>,
        settle: (TableState, Uuid) -> Pair<TableState, Map<Uuid, Int>> = { table, _ -> table to table.players.associate { it.id to 0 } },
        classification: RoundOutcomePresentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
        abortAdopted: Boolean = true,
        moduleRegistry: MahjongModuleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        val repository: GameRepository = FakeGameRepository(),
    ) {
        /** 規則被詢問的次數。 */
        var resolverCalls = 0

        /** 要求中止時指定的對局與原因。 */
        val aborts = mutableListOf<Pair<Game, String>>()

        /** 牌譜草稿。只適用於測試倉庫。 */
        val historyDrafts get() = (repository as FakeGameRepository).historyDrafts

        /** 四人測試桌況。 */
        val table = FakeRiichiTableStateFactory.create(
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
                        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI
                        override val priority: Int = 0

                        override fun resolve(tableState: TableState, ruleModule: MahjongRuleModule<*>): ResolvedRoundOutcome {
                            resolverCalls++
                            val (settledTableState, scoreDeltas) = settle(tableState, winnerId)
                            return ResolvedRoundOutcome(
                                id = "test:special_win",
                                settledTableState = settledTableState,
                                beneficiaryPlayerIds = setOf(winnerId),
                                scoreDeltas = scoreDeltas,
                                transitionDirective = RoundTransitionDirective.PassToNextSeat,
                                presentationClassification = classification,
                            )
                        }
                    },
                )
                freeze()
            },
            winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                failurePolicy = ExtensionFailurePolicy.Default,
                failureReporter = WinSettlementDetailFailureReporter.NONE,
            ).apply {
                register(
                    definition = WinSettlementDetailResolverDefinition(
                        ruleModuleId = RiichiRuleModuleIds.RIICHI,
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
            abortGameHandler = GameAbortHandler { expectedGame, reasonId, _ ->
                aborts += expectedGame to reasonId
                abortAdopted
            },
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        /**
         * 經正式的寫入路徑，在倉庫目前的對局上記錄牌山已摸完。
         *
         * @return 記錄的憑據。
         */
        suspend fun recordExhaustedWall(): RoundConclusionCredential = checkNotNull(
            repository.updateGameConcluding<GameError>(gameId = gameId, exhaustedWall = { it as? GameError.WallExhausted }) { game ->
                game to GameError.WallExhausted(gameId, RoundDecisionBasis.of(checkNotNull(game)))
            }.credential,
        )

        /**
         * 記錄牌山已摸完後判定特殊結果。
         *
         * @return 判定結果。
         */
        suspend fun resolve(): ResolvePostReactionRoundOutcomeUseCase.Result = useCase(recordExhaustedWall())
    }

    private companion object {
        /**
         * 比較排名時一律失敗、其餘照日麻規則的模組。
         *
         * @property delegate 提供其餘日麻行為的規則模組。
         */
        class FailingRankingRuleModule(private val delegate: RiichiRuleModule) : MahjongRuleModule<RiichiRuleConfig> by delegate {
            override fun compareForRoundRanking(): Comparator<RankablePlayer> = Comparator { _, _ -> error("test ranking failure") }
        }

        /** 測試用的詳情欄位。 */
        val DETAIL_FIELD = WinSettlementDetailField("test:field", WinSettlementDetailValue.Entries(listOf(WinSettlementDetailEntry("test:entry"))))
    }
}
