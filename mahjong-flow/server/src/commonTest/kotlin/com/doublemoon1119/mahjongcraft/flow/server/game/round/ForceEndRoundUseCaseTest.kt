package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameter
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndParameterValues
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [ForceEndRoundUseCase] 的接受、拒絕與換局結果。 */
class ForceEndRoundUseCaseTest {
    /**
     * 強制結束與換局的測試環境。
     *
     * @param registerModules 註冊這個測試使用的規則模組。
     * @property resolverRegistry 規則選擇流程。
     */
    private class Fixtures(
        registerModules: MahjongModuleRegistryImpl.() -> Unit = { registerBundledRuleModules(this) },
        val resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    ) {
        val gameId = Uuid.random()
        val gameRepo = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().apply(registerModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val busyGate = FakeGamePresentationBusyGate()
        val useCase = ForceEndRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolverRegistry,
            presentationPublisher = presentationPublisher,
            presentationBusyGate = busyGate,
            drawPresentation = ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry),
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        private val advanceRoundUseCase = AdvanceRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = HandSortPreferenceStore(),
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = emptyRuleDecisionResolverRegistry(),
            abortGameHandler = GameAbortHandler { _, _, _ -> false },
            absenceSettings = MatchAbsenceSettings.DISABLED,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        /** 倉庫目前的對局。 */
        val game: Game get() = checkNotNull(gameRepo.peekGame(gameId))

        /**
         * 以倉庫目前的對局與載入代數強制結束本局。
         *
         * @param values 寫出的參數。
         * @return 結果。
         */
        suspend fun forceEnd(values: Map<String, ForcedRoundEndValue> = emptyMap()): ForcedRoundEndResult = useCase(game, gameRepo.loadGeneration(), values)

        /**
         * 跳過局末規則選擇，排定並執行換局。
         *
         * @param endsMatch 預期這次換局結束整場。
         * @return 換局後的桌況。
         */
        suspend fun advance(endsMatch: Boolean = false): TableState {
            val scheduled = game.copy(pendingTransition = PendingGameTransition.AdvanceRound)
            gameRepo.setGame(scheduled)
            assertIs<Outcome.Success<*>>(advanceRoundUseCase(scheduled))
            assertEquals(endsMatch, game.isMatchOver, "${game.matchEndReasonId} ${game.tableState.players.map { it.score }} ${game.tableState.roundNumber}")
            return game.tableState
        }

        /**
         * 確認對局沒有改變、沒有排入呈現，而且呈現預備已釋放。
         *
         * @param before 指令之前的對局。
         */
        fun assertUntouched(before: Game) {
            assertEquals(before, game)
            assertEquals(0, presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
            assertEquals(false, presentationPublisher.isRoundConclusionReserved(gameId))
        }
    }

    /** 沒寫參數時本局強制結束：分數、供託與公開的牌不變，摘要交給規則照常計算本場數，結算呈現只排入一次。 */
    @Test
    fun `forcing the round end keeps scores and hands and queues the presentation once`() = runTest {
        val fixtures = Fixtures()
        val table = riichiTable(fixtures.gameId, comboCount = 2, riichiSticks = 1)
        fixtures.gameRepo.setTableState(table)

        assertEquals(ForcedRoundEndResult.Ended, fixtures.forceEnd())

        val ended = fixtures.game
        assertEquals(TurnPhase.RoundOver(RoundConclusion.ForcedEnd), ended.tableState.turnPhase)
        assertEquals(table.players.map { it.score }, ended.tableState.players.map { it.score })
        assertEquals(table.components, ended.tableState.components)
        assertEquals(table.publicTileEvidenceIds, ended.tableState.publicTileEvidenceIds)
        assertEquals(emptyList(), ended.tableState.revealedHandSettlements)
        val summary = checkNotNull(ended.roundCompletion)
        assertEquals(RoundCompletionClassification.FORCED_END, summary.classification)
        assertEquals(RoundConclusion.ForcedEnd.OUTCOME_ID, summary.outcomeId)
        assertEquals(RoundTransitionDirective.PassToNextSeat, summary.transitionDirective)
        assertNull(summary.nextComboCountOverride)
        assertIs<PendingGameTransition.BeginRoundEndDecision>(ended.pendingTransition)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(fixtures.gameId))
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getRoundConclusionReservationEvents(fixtures.gameId),
        )

        val next = fixtures.advance()
        assertEquals(table.players[1].id, next.dealerPlayerId)
        assertEquals(3, next.comboCount)
        assertEquals(table.components, next.components)
    }

    /** 寫明連莊與本場數時，下一局由同一位莊家開始，本場數就是寫出的值；本場數已達上限時也能換局。 */
    @Test
    fun `explicit dealer and combo values decide the next round`() = runTest {
        val fixtures = Fixtures()
        val table = riichiTable(fixtures.gameId, comboCount = TableState.MAX_COMBO_COUNT)
        fixtures.gameRepo.setTableState(table)

        assertEquals(ForcedRoundEndResult.Ended, fixtures.forceEnd(mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(0))))

        assertEquals(RoundTransitionDirective.RepeatDealer, fixtures.game.roundCompletion?.transitionDirective)
        assertEquals(0, fixtures.game.roundCompletion?.nextComboCountOverride)
        val next = fixtures.advance()
        assertEquals(table.dealerPlayerId, next.dealerPlayerId)
        assertEquals(0, next.comboCount)
    }

    /** 寫明過莊與本場數 5 時，下一局換下一位莊家，本場數是 5。 */
    @Test
    fun `passing the deal with an explicit combo uses that combo`() = runTest {
        val fixtures = Fixtures()
        val table = riichiTable(fixtures.gameId)
        fixtures.gameRepo.setTableState(table)

        assertEquals(ForcedRoundEndResult.Ended, fixtures.forceEnd(mapOf("dealer" to ForcedRoundEndValue.Choice("pass"), "combo" to ForcedRoundEndValue.WholeNumber(5))))

        val next = fixtures.advance()
        assertEquals(table.players[1].id, next.dealerPlayerId)
        assertEquals(5, next.comboCount)
    }

    /** 已結束、正在收尾（包括已記下牌山摸完）、開著選擇或已結束本局時拒絕，對局不變。 */
    @Test
    fun `unstable phases are rejected without changes`() = runTest {
        val cases: List<(Game) -> Game> = listOf(
            { it.copy(isMatchOver = true) },
            { it.copy(pendingTransition = PendingGameTransition.AdvanceRound) },
            { it.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(instance = 1L)) },
            { it.copy(pendingRuleDecision = openDecision(it)) },
            { it.copy(tableState = it.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ForcedEnd))) },
        )
        cases.forEach { change ->
            val fixtures = Fixtures()
            fixtures.gameRepo.setTableState(riichiTable(fixtures.gameId))
            fixtures.gameRepo.setGame(change(fixtures.game))
            val before = fixtures.game

            assertIs<ForcedRoundEndResult.Rejected>(fixtures.forceEnd())

            fixtures.assertUntouched(before)
        }
    }

    /** 等其他玩家決定要不要鳴牌，或要不要搶槓時拒絕。 */
    @Test
    fun `reaction phases are rejected`() = runTest {
        val phases: List<(TableState) -> TurnPhase> = listOf(
            { table ->
                TurnPhase.AwaitingDiscardReaction(
                    reaction = PendingReaction(
                        discarderId = table.players[0].id,
                        tileId = Uuid.random(),
                        eligiblePlayerIds = setOf(table.players[1].id),
                        ronPlayerIds = emptySet(),
                        id = Uuid.random(),
                    ),
                )
            },
            { table ->
                val robbed = FakeIdentifiedTileFactory.create(Tile.Honor.White)
                TurnPhase.AwaitingRobbingReaction(
                    reaction = PendingRobbingReaction(
                        declarerId = table.players[0].id,
                        declaredAction = GameAction.Kan(GameAction.KanType.ADDED_KAN, robbed.id, emptyList()),
                        robbedTile = robbed,
                        eligiblePlayerIds = setOf(table.players[1].id),
                        id = Uuid.random(),
                    ),
                )
            },
        )
        phases.forEach { phase ->
            val fixtures = Fixtures()
            val table = riichiTable(fixtures.gameId)
            fixtures.gameRepo.setTableState(table.copy(turnPhase = phase(table)))
            val before = fixtures.game

            assertIs<ForcedRoundEndResult.Rejected>(fixtures.forceEnd())

            fixtures.assertUntouched(before)
        }
    }

    /** 讀取對局之後牌桌才開始播放其他呈現時，寫入當下拒絕；這次指令自己的預備不算。 */
    @Test
    fun `a table that becomes busy after the read is rejected`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(riichiTable(fixtures.gameId))
        val read = fixtures.game
        val generation = fixtures.gameRepo.loadGeneration()
        fixtures.busyGate.setBusy(fixtures.gameId, true)

        assertIs<ForcedRoundEndResult.Rejected>(fixtures.useCase(read, generation, emptyMap()))

        fixtures.assertUntouched(read)
    }

    /** 規則在摸牌後會開選擇視窗時拒絕，重新載入之後以新的載入代數讀取時也一樣；試算失敗時回報規則失敗並附上失敗，不中止這一場。 */
    @Test
    fun `a pending draw follow up decision is rejected`() = runTest {
        listOf(false, true).forEach { reloaded ->
            val opening = Fixtures(resolverRegistry = drawFollowUpRegistry { state -> RuleDecisionStep(stepId = "test:follow_up", stepIndex = 0, inputSpecsByPlayerId = mapOf(state.currentPlayer.id to RuleDecisionInputSpec.Confirmation)) })
            opening.gameRepo.setTableState(riichiTable(opening.gameId))
            if (reloaded) opening.gameRepo.reload()
            val beforeOpening = opening.game

            assertIs<ForcedRoundEndResult.Rejected>(opening.forceEnd(), "reloaded $reloaded")
            opening.assertUntouched(beforeOpening)
        }

        val checkFailure = IllegalStateException("follow-up check failed")
        val failing = Fixtures(resolverRegistry = drawFollowUpRegistry { throw checkFailure })
        failing.gameRepo.setTableState(riichiTable(failing.gameId))
        val beforeFailure = failing.game

        assertEquals(checkFailure, assertIs<ForcedRoundEndResult.RuleFailed>(failing.forceEnd()).failure)
        failing.assertUntouched(beforeFailure)
    }

    /** 不認得的參數、不接受的值與規則拒絕時拒絕；規則換算出不合法的下一任莊家或換算失敗時回報規則失敗。對局都不變。 */
    @Test
    fun `invalid parameters and rule rejections are rejected`() = runTest {
        listOf(
            mapOf("seat" to ForcedRoundEndValue.Choice("east")),
            mapOf("dealer" to ForcedRoundEndValue.Choice("stay")),
            mapOf("combo" to ForcedRoundEndValue.WholeNumber(100)),
        ).forEach { values ->
            val fixtures = Fixtures()
            fixtures.gameRepo.setTableState(riichiTable(fixtures.gameId))
            val before = fixtures.game

            assertIs<ForcedRoundEndResult.Rejected>(fixtures.forceEnd(values))

            fixtures.assertUntouched(before)
        }
        val resolveFailure = IllegalStateException("resolve failed")
        listOf<Pair<(TableState) -> ForcedRoundEndResolution, (ForcedRoundEndResult) -> Unit>>(
            { _: TableState -> ForcedRoundEndResolution.Rejected("not now") } to { result -> assertEquals(ForcedRoundEndResult.Rejected("not now"), result) },
            { state: TableState -> ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassTo(state.dealerPlayerId), null) } to { result -> assertNull(assertIs<ForcedRoundEndResult.RuleFailed>(result).failure) },
            { _: TableState -> ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassTo(Uuid.random()), null) } to { result -> assertNull(assertIs<ForcedRoundEndResult.RuleFailed>(result).failure) },
            { _: TableState -> throw resolveFailure } to { result -> assertEquals(resolveFailure, assertIs<ForcedRoundEndResult.RuleFailed>(result).failure) },
        ).forEach { (resolve, check) ->
            val fixtures = Fixtures(registerModules = { registerCustomForcedEnd(resolve) })
            fixtures.gameRepo.setTableState(riichiTable(fixtures.gameId))
            val before = fixtures.game

            check(fixtures.forceEnd(mapOf("target" to ForcedRoundEndValue.Choice("any"))))

            fixtures.assertUntouched(before)
        }
    }

    /** 只用公開 API 的第三方規則可以宣告自己的參數，換算出的下一任莊家照常套用。 */
    @Test
    fun `a third party rule declares its own parameters`() = runTest {
        val fixtures = Fixtures(registerModules = { registerCustomForcedEnd { state -> ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassTo(state.players[2].id), 7) } })
        val table = riichiTable(fixtures.gameId)
        fixtures.gameRepo.setTableState(table)

        assertEquals(ForcedRoundEndResult.Ended, fixtures.forceEnd(mapOf("target" to ForcedRoundEndValue.Choice("any"))))

        assertEquals(RoundTransitionDirective.PassTo(table.players[2].id), fixtures.game.roundCompletion?.transitionDirective)
        assertEquals(7, fixtures.game.roundCompletion?.nextComboCountOverride)
    }

    /** 同一份對局下第二次指令時本局已結束，只結束一次、只呈現一次。 */
    @Test
    fun `a repeated command ends the round once`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(riichiTable(fixtures.gameId))
        val read = fixtures.game
        val generation = fixtures.gameRepo.loadGeneration()

        assertEquals(ForcedRoundEndResult.Ended, fixtures.useCase(read, generation, emptyMap()))
        val ended = fixtures.game
        assertIs<ForcedRoundEndResult.Rejected>(fixtures.useCase(read, generation, emptyMap()))

        assertEquals(ended, fixtures.game)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(fixtures.gameId))
    }

    /** 讀取之後重新載入同一份存檔、場地已換到下一局，或同一張牌桌已換成另一場時拒絕，對局不變也不呈現。 */
    @Test
    fun `a reload or a later round rejects the command`() = runTest {
        val reloaded = Fixtures()
        reloaded.gameRepo.setTableState(riichiTable(reloaded.gameId))
        val read = reloaded.game
        val generation = reloaded.gameRepo.loadGeneration()
        reloaded.gameRepo.reload()
        val beforeReload = reloaded.game

        assertIs<ForcedRoundEndResult.Rejected>(reloaded.useCase(read, generation, emptyMap()))
        reloaded.assertUntouched(beforeReload)

        val moved = Fixtures()
        moved.gameRepo.setTableState(riichiTable(moved.gameId))
        val stale = moved.game
        moved.gameRepo.setGame(stale.copy(tableState = stale.tableState.copy(roundSerial = stale.tableState.roundSerial + 1)))
        val beforeMove = moved.game

        assertIs<ForcedRoundEndResult.Rejected>(moved.useCase(stale, moved.gameRepo.loadGeneration(), emptyMap()))
        moved.assertUntouched(beforeMove)

        val replaced = Fixtures()
        replaced.gameRepo.setTableState(riichiTable(replaced.gameId))
        val oldMatch = replaced.game
        replaced.gameRepo.setGame(oldMatch.copy(matchId = Uuid.random()))
        val beforeReplace = replaced.game

        assertIs<ForcedRoundEndResult.Rejected>(replaced.useCase(oldMatch, replaced.gameRepo.loadGeneration(), emptyMap()))
        replaced.assertUntouched(beforeReplace)
    }

    /** 最後一局過莊時照常進入終局判定：有人達到目標點數時整場結束，沒有人達到時延長到南一局（局數從東一局起算，南一局是第五局）。 */
    @Test
    fun `passing the deal in the final round ends or extends the match`() = runTest {
        val ending = Fixtures()
        ending.gameRepo.setTableState(finalRoundTable(ending.gameId, scores = listOf(35_000, 25_000, 20_000, 20_000)))

        assertEquals(ForcedRoundEndResult.Ended, ending.forceEnd())
        ending.advance(endsMatch = true)

        val extending = Fixtures()
        val table = finalRoundTable(extending.gameId, scores = List(4) { 25_000 })
        extending.gameRepo.setTableState(table)

        assertEquals(ForcedRoundEndResult.Ended, extending.forceEnd())
        val next = extending.advance()
        assertEquals(Wind.SOUTH, next.prevalentWind)
        assertEquals(5, next.roundNumber)
        assertEquals(table.players[0].id, next.dealerPlayerId)
    }

    /** 三人日麻與台灣照各自的換局規則：沒寫參數時，日麻過莊本場數加一，台灣過莊歸零；寫明連莊與本場數時照寫出的值。 */
    @Test
    fun `three player riichi and taiwan advance by their own rules`() = runTest {
        val tables: List<Pair<(Uuid) -> TableState, Int>> = listOf(
            { id: Uuid -> threePlayerTable(id) } to 3,
            { id: Uuid -> taiwanTable(id) } to 0,
        )
        tables.forEach { (create, passedCombo) ->
            val passing = Fixtures()
            val table = create(passing.gameId)
            passing.gameRepo.setTableState(table)

            assertEquals(ForcedRoundEndResult.Ended, passing.forceEnd())
            val passed = passing.advance()
            assertEquals(table.players[1].id, passed.dealerPlayerId, table.config::class.simpleName)
            assertEquals(passedCombo, passed.comboCount, table.config::class.simpleName)

            val repeating = Fixtures()
            val repeatTable = create(repeating.gameId)
            repeating.gameRepo.setTableState(repeatTable)

            assertEquals(ForcedRoundEndResult.Ended, repeating.forceEnd(mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(6))))
            val repeated = repeating.advance()
            assertEquals(repeatTable.players[0].id, repeated.dealerPlayerId, table.config::class.simpleName)
            assertEquals(6, repeated.comboCount, table.config::class.simpleName)
        }
    }

    /**
     * 只在摸牌後的時間點回傳指定步驟的規則選擇流程。
     *
     * @property step 摸牌後的步驟；丟出例外代表試算失敗。
     */
    private class DrawFollowUpResolver(private val step: (TableState) -> RuleDecisionStep?) : RuleDecisionResolver {
        override val ruleModuleId: String = BUNDLED_RIICHI_ID

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = if (timing == RuleDecisionTiming.DRAW_FOLLOW_UP) step(tableState) else null

        override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 以委派保留日麻規則、只換掉強制結束參數的第三方規則。
     *
     * @param delegate 提供其餘規則的日麻規則。
     * @property resolveWith 換算方式。
     */
    private class CustomForcedEndModule(
        delegate: RiichiRuleModule,
        private val resolveWith: (TableState) -> ForcedRoundEndResolution,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        override fun forcedRoundEndDeclaration(): ForcedRoundEndDeclaration = object : ForcedRoundEndDeclaration {
            override val parameters: List<ForcedRoundEndParameter> = listOf(ForcedRoundEndParameter("target", ForcedRoundEndParameterValues.Choices(listOf("any"))))

            override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResolution = resolveWith(tableState)
        }
    }

    private companion object {
        /** 內建日麻規則的模組 ID。 */
        val BUNDLED_RIICHI_ID: String = RiichiRuleModuleIds.RIICHI

        /**
         * 以第三方規則取代日麻設定使用的規則，只換掉強制結束參數。
         *
         * @receiver 模組登錄表。
         * @param resolve 換算方式。
         */
        fun MahjongModuleRegistryImpl.registerCustomForcedEnd(resolve: (TableState) -> ForcedRoundEndResolution) {
            register(
                definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:forced_end") { config, id ->
                    CustomForcedEndModule(RiichiRuleModule(id, config), resolve)
                },
            )
        }

        /**
         * 建立輪到東家摸牌後打牌的四人日麻桌。
         *
         * @param gameId 牌桌識別碼。
         * @param comboCount 本場數。
         * @param riichiSticks 桌上的立直棒支數。
         * @return 桌況。
         */
        fun riichiTable(gameId: Uuid, comboCount: Int = 0, riichiSticks: Int = 0): TableState = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it).copy(score = 25_000) },
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            comboCount = comboCount,
            turnPhase = TurnPhase.AwaitingDiscard,
            components = riichiTableComponents(potPoints = riichiSticks * 1_000),
        )

        /**
         * 建立東風戰最後一局（東四局，北家坐莊）、輪到莊家打牌的四人日麻桌。
         *
         * @param gameId 牌桌識別碼。
         * @param scores 依座位排列的分數。
         * @return 桌況。
         */
        fun finalRoundTable(gameId: Uuid, scores: List<Int>): TableState {
            val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).zip(scores) { wind, score -> FakeMahjongPlayerFactory.create(initialSeat = wind).copy(score = score) }
            return FakeRiichiTableStateFactory.create(
                id = gameId,
                players = players,
                dealerPlayerId = players[3].id,
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                roundNumber = 4,
                currentPlayerIndex = 3,
                turnPhase = TurnPhase.AwaitingDiscard,
            )
        }

        /**
         * 建立本場數 2、輪到東家打牌的三人日麻桌。
         *
         * @param gameId 牌桌識別碼。
         * @return 桌況。
         */
        fun threePlayerTable(gameId: Uuid): TableState = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST).map { FakeMahjongPlayerFactory.create(initialSeat = it).copy(score = 35_000) },
            config = ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.East),
            comboCount = 2,
            turnPhase = TurnPhase.AwaitingDiscard,
        )

        /**
         * 建立本場數 2、輪到東家打牌的台灣麻將桌。
         *
         * @param gameId 牌桌識別碼。
         * @return 桌況。
         */
        fun taiwanTable(gameId: Uuid): TableState = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it, discardPile = TaiwanDiscardPile()).copy(score = 25_000) },
            config = TaiwanRuleConfig(gameLength = TaiwanGameLength.East),
            comboCount = 2,
            turnPhase = TurnPhase.AwaitingDiscard,
        )

        /**
         * 只有摸牌後步驟的規則選擇流程登錄表。
         *
         * @param begin 摸牌後的步驟；丟出例外代表試算失敗。
         * @return 登錄表。
         */
        fun drawFollowUpRegistry(begin: (TableState) -> RuleDecisionStep?): RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { register(DrawFollowUpResolver(begin)) }

        /**
         * 建立一個開著的規則選擇視窗。
         *
         * @param game 對局。
         * @return 視窗。
         */
        fun openDecision(game: Game): PendingRuleDecision = PendingRuleDecision.open(
            step = RuleDecisionStep(stepId = "test:open", stepIndex = 0, inputSpecsByPlayerId = mapOf(game.tableState.currentPlayer.id to RuleDecisionInputSpec.Confirmation)),
            timing = RuleDecisionTiming.DRAW_FOLLOW_UP,
        )
    }
}
