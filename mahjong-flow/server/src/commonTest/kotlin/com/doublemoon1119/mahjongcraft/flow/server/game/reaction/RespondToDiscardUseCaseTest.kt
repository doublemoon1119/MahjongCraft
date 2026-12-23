package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.CompletedGameActionContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.PostActionExhaustiveDrawResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.capturing
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAsSingleWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.round.assertExhaustedWallRecorded
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DiscardReactionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.completeRiichiReservedWall
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.withFirstKanPhysicalWallLayout
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.visibleTiles
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPendingKanDoraReveal
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.tileArea
import com.doublemoon1119.mahjongcraft.testing.logic.table.tileRegion
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [RespondToDiscardUseCase] 的單元測試類別。
 *
 * 驗證捨牌反應視窗的回應、放過的牌的記錄、碰/槓優先於吃的結算順序、多人等待到齊才結算、
 * 包牌責任觸發、一發失效，以及各種驗證失敗案例。
 */
class RespondToDiscardUseCaseTest {

    /** 受測對局的識別碼。 */
    private val gameId = Uuid.random()

    /** 進行捨牌的玩家識別碼。 */
    private val discarderId = Uuid.random()

    /** 送出反應的玩家識別碼。 */
    private val responderId = Uuid.random()

    /**
     * 組成受測用例及記錄副作用的記憶體替身。
     *
     * @param postActionExhaustiveDrawResolverRegistry 動作後途中流局的解析器註冊中心。
     * @param winCelebrationCueResolverRegistry 提供和牌演出展示理由的登記表。
     */
    private class Fixtures(
        postActionExhaustiveDrawResolverRegistry: PostActionExhaustiveDrawResolverRegistry =
            PostActionExhaustiveDrawResolverRegistry().apply { freeze() },
        winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
    ) {
        /** 保存權威桌況與歷史事實的測試資料倉庫。 */
        val gameRepo = FakeGameRepository()

        /** 已註冊內建規則的模組註冊中心。 */
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

        /** 保存手牌排序偏好的元件。 */
        val handSortPreferenceStore = HandSortPreferenceStore()

        /** 記錄呈現要求的發布替身。 */
        val presentationPublisher = FakeGamePresentationPublisher()

        /** 暫存待發布的和牌呈現要求。 */
        val winPresentationHandoff = WinPresentationHandoff()

        /** 和牌明細的解析器註冊中心。 */
        val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
            RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
            freeze()
        }

        /** 受測捨牌反應用例。 */
        private val useCaseDelegate = RespondToDiscardUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        )

        /** 以目前權威反應視窗的識別碼提交測試反應。 */
        val useCase = CurrentReactionSubmission(gameRepo, useCaseDelegate)
    }

    /**
     * 讓既有用例案例提交目前視窗。測試過期視窗時則直接使用正式用例。
     *
     * @property repository 提供測試當下的反應視窗。
     * @property delegate 實際執行權威驗證的用例。
     */
    private class CurrentReactionSubmission(
        private val repository: FakeGameRepository,
        private val delegate: RespondToDiscardUseCase,
    ) {
        /**
         * 由目前視窗建立反應。不存在視窗的拒絕案例仍交由用例檢查。
         *
         * @param gameId 測試對局。
         * @param playerId 提交玩家。
         * @param action 提交的反應。
         * @return 正式用例的執行結果。
         */
        suspend operator fun invoke(gameId: Uuid, playerId: Uuid, action: GameAction): Outcome<Unit, GameError> = delegate(
            gameId = gameId,
            playerId = playerId,
            action = action,
            reactionId = repository.getTableState(gameId)?.pendingReaction?.id ?: Uuid.random(),
        )
    }

    /**
     * 建立每次完成捨牌都要求途中流局的測試登記表。
     *
     * @return 已凍結、用於驗證反應結算優先序的判定器登記表。
     */
    private fun alwaysAbortAfterDiscardRegistry(): PostActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
        register(
            resolver = object : PostActionExhaustiveDrawResolver {
                override val id: String = "mahjongcraft:test_abort_after_discard"
                override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI
                override val priority: Int = 0

                override fun resolve(
                    context: CompletedGameActionContext,
                    ruleModule: MahjongRuleModule<*>,
                ): ExhaustiveDrawReason? = RiichiExhaustiveDrawReason.SuukanNagare.takeIf {
                    context.action is GameAction.Discard
                }
            },
        )
        freeze()
    }

    /**
     * 驗證唯一有資格的玩家選擇過牌時：若原本可以碰，把該牌記入放過清單。且因反應視窗已經齊全（無人動作），
     * 直接推進到下一位玩家並清除反應視窗。
     *
     * 以目前的遊戲為預期遊戲執行，確認命令只寫入這一局一次（AI 命令的條件式提交契約）。
     */
    @Test
    fun `test pass on lone pon-eligible player records passed tile and advances turn`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.White), FakeIdentifiedTileFactory.create(Tile.Honor.White)) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.gameRepo.runAsSingleWrite(gameId) { fixtures.useCase(gameId, responderId, GameAction.Pass) }

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction, "Everyone eligible has responded, so the reaction window should close.")
        assertTrue(
            actual = fixtures.gameRepo.historyDrafts.none { (it.fact as? HistoryFact.ActionAccepted)?.action is GameAction.ExhaustiveDraw },
            message = "An ordinary pass must not record an exhaustive draw action.",
        )
        assertEquals(1, newState.currentPlayerIndex, "No one acted, so turn should advance like the normal discard flow.")
        assertEquals(TurnPhase.AwaitingDraw, newState.turnPhase)
        val updatedResponder = newState.players.first { it.id == responderId }
        assertTrue(
            actual = Tile.Honor.White in updatedResponder.passedTilesInRound,
            message = "Passing on an available Pon should record the tile for the rules to judge (temporary furiten in riichi).",
        )
        assertTrue(
            actual = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty(),
            message = "A pass moves nothing, so the next draw must not wait for a presentation that would reveal it.",
        )
    }

    /** 明槓後捨出的牌大家都過牌時，等待中的槓寶牌在這一刻翻開，仍要呈現一步，不等下一次摸牌。 */
    @Test
    fun `an all-pass response that reveals a kan dora is presented`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(id = discarderId, initialSeat = Wind.EAST, discardPile = FakeDiscardPile().discardTile(discardedTile))
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(Tile.Honor.White, Tile.Honor.White, Tile.Honor.North).map(FakeIdentifiedTileFactory::create)),
        )
        val progress = RiichiWallProgress(
            completedSupplementalDrawCount = 1,
            revealedKanDoraCount = 0,
            pendingKanDoraReveals = listOf(RiichiPendingKanDoraReveal(discarderId, GameAction.KanType.OPEN_KAN, 1)),
        )
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(discarder, responder),
                config = RiichiRuleConfig(),
                currentPlayerIndex = 0,
                pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
                reservedWallTiles = List(14) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it % 9 + 1)) },
                components = riichiTableComponents(wallProgress = progress),
            ),
        )

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val step = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).single().single()
        assertEquals(1, step.tableState.riichiWallProgress().revealedKanDoraCount)
        assertEquals(TurnPhase.AwaitingDraw, step.tableState.turnPhase)
    }

    /** 驗證無人榮和時，途中流局優先於碰牌，保留牌河，並於同一交易記錄唯一流局事實。 */
    @Test
    fun `test post-action abortive draw takes priority over pon after reactions complete`() = runTest {
        val fixtures = Fixtures(alwaysAbortAfterDiscardRegistry())
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = handTiles + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(discarder, responder),
                config = RiichiRuleConfig(),
                currentPlayerIndex = 0,
                pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
            ),
        )

        val result = fixtures.useCase(
            gameId = gameId,
            playerId = responderId,
            action = GameAction.Pon(discardedTile.id, handTiles.map { it.id }),
        )

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertTrue(newState.players.first { it.id == responderId }.hand.melds.isEmpty())
        assertFalse(newState.players.first { it.id == discarderId }.discardPile.entries.last().isTaken)
        val expected = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuukanNagare)
        assertTrue(newState.players.all { it.actionHistory.lastOrNull() == expected })
        val drafts = fixtures.gameRepo.historyDrafts
        assertEquals(3, drafts.size)
        assertTrue(drafts[0].fact is HistoryFact.ActionAccepted)
        assertTrue(drafts[1].fact is HistoryFact.ReactionResolved)
        val drawDraft = drafts.single { (it.fact as? HistoryFact.ActionAccepted)?.action == expected }
        assertEquals(discarderId, drawDraft.actorPlayerId)
        val drawFact = drawDraft.fact as HistoryFact.ActionAccepted
        assertEquals(newState.players.associate { it.id to it.score }, drawFact.result.scoresByPlayerId)
        assertTrue(drafts.none { it.fact is HistoryFact.WinSettled })
        assertTrue(newState.players.all { player -> player.actionHistory.count { it == expected } == 1 })
    }

    /** 四家立直於最後回應過牌後成立，流局事實只記錄一次並保留原捨牌者。 */
    @Test
    fun `four riichi after the final pass records one abortive draw action`() = runTest {
        val registry = PostActionExhaustiveDrawResolverRegistry().apply {
            RiichiMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
            freeze()
        }
        val fixtures = Fixtures(registry)
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).mapIndexed { index, wind ->
            FakeMahjongPlayerFactory.create(
                id = when (index) {
                    0 -> discarderId
                    1 -> responderId
                    else -> Uuid.random()
                },
                initialSeat = wind,
                discardPile = if (index == 0) FakeDiscardPile().discardTile(discardedTile) else FakeDiscardPile(),
                hand = if (index == 1) {
                    Hand(
                        tiles = (listOf(1, 2, 3, 4).flatMap { value -> List(3) { Tile.Numeric(Tile.Suit.Character, value) } } + Tile.Honor.White)
                            .map(FakeIdentifiedTileFactory::create),
                    )
                } else {
                    Hand()
                },
                components = riichiDeclarationComponents(declarationTile = discardedTile),
            ).let { player ->
                if (index == 0) player.copy(actionHistory = listOf(RIICHI_GAME_ACTION, GameAction.Discard(discardedTile.id))) else player
            }
        }
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = players,
                config = RiichiRuleConfig(),
                currentPlayerIndex = 0,
                pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
            ),
        )

        assertTrue(fixtures.useCase(gameId, responderId, GameAction.Pass) is Outcome.Success)

        val expected = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)
        val draft = fixtures.gameRepo.historyDrafts.single { (it.fact as? HistoryFact.ActionAccepted)?.action == expected }
        assertEquals(discarderId, draft.actorPlayerId)
        val state = assertNotNull(fixtures.gameRepo.getTableState(gameId))
        assertNull(state.pendingReaction)
        assertEquals(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)), state.turnPhase)
        assertTrue(state.players.all { player -> player.actionHistory.count { it == expected } == 1 })
        assertEquals(players.map { it.score }, state.players.map { it.score })
    }

    /**
     * 驗證全員過牌、推進回合時會跳過座位表上相鄰但已結束本局的玩家，直接輪到下一位
     * 仍在本局中的玩家。
     */
    @Test
    fun `test pass advances turn past a finished player to the next active one`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val finishedPlayerId = Uuid.random()
        val finishedPlayer = FakeMahjongPlayerFactory.create(id = finishedPlayerId, initialSeat = Wind.SOUTH)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.WEST,
            hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.White), FakeIdentifiedTileFactory.create(Tile.Honor.White)) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, finishedPlayer, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
            finishedPlayerIds = setOf(finishedPlayerId),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertEquals(2, newState.currentPlayerIndex, "Turn should skip the finished player and go to the next active one.")
    }

    /**
     * 驗證單一有資格的玩家選擇碰牌時，正確套用副露、標記捨牌已被鳴走，並將回合交給碰牌的玩家。
     */
    @Test
    fun `test pon success applies meld marks discard taken and advances to winner`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(handTile1, handTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, listOf(handTile1.id, handTile2.id)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertEquals(1, newState.currentPlayerIndex, "Turn should move to the player who claimed the meld.")
        assertEquals(TurnPhase.AwaitingDiscard, newState.turnPhase, "A claimed pon must be followed by a discard, not a draw.")

        val winner = newState.players.first { it.id == responderId }
        assertEquals(listOf<Tile>(Tile.Honor.North), winner.hand.tiles.map { it.tile }, "Both matching hand tiles should be consumed into the meld.")
        val meld = winner.hand.melds.single()
        assertEquals(MeldType.Pon, meld.type)
        assertEquals(setOf(handTile1, handTile2, discardedTile), meld.tiles.toSet())

        val newDiscarder = newState.players.first { it.id == discarderId }
        assertTrue(newDiscarder.discardPile.entries.last().isTaken, "The claimed discard should be marked as taken.")
    }

    /**
     * 驗證碰牌成立時送出一步：捨牌與兩張手牌同時移入得標玩家的副露，並宣告碰。
     */
    @Test
    fun `test pon success presents one step moving the claimed tiles into the meld`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(handTile1, handTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val pon = GameAction.Pon(discardedTile.id, listOf(handTile1.id, handTile2.id))
        fixtures.useCase(gameId, responderId, pon)

        val step = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).single().single()
        assertEquals(fixtures.gameRepo.getTableState(gameId), step.tableState)
        assertEquals(listOf<TableStepEvent>(TableStepEvent.ActionDeclared(responderId, pon)), step.events)
        listOf(handTile1, handTile2, discardedTile).forEach { tile ->
            val area = assertNotNull(step.tableState.tileArea(tile.id))
            assertEquals(TileRegion.MELD, area.region)
            assertEquals(responderId, area.ownerId)
        }
    }

    /**
     * 驗證碰牌時，若 [GameAction.Pon.withTiles] 指定使用一般牌（而非赤五），實際執行會嚴格依照
     * 該指定消耗手牌，赤五保留在手牌中、不會被誤消耗進副露——確保實際執行路徑與
     * `RiichiLegalActionValidator` 的候選產生邏輯（優先用一般牌組成刻子）一致。
     */
    @Test
    fun `test pon with withTiles specifying plain tiles keeps red five in hand`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val plainFive1 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val plainFive2 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val redFive = FakeIdentifiedTileFactory.create(RiichiTileValues.redFive(Tile.Suit.Character))
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(redFive, plainFive1, plainFive2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, listOf(plainFive1.id, plainFive2.id)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val winner = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == responderId }
        assertEquals(listOf(redFive), winner.hand.tiles.filter { it.tile != Tile.Honor.North }, "The red five was not in withTiles, so it should remain in hand.")
        val meld = winner.hand.melds.single()
        assertEquals(setOf(plainFive1, plainFive2, discardedTile), meld.tiles.toSet())
    }

    /**
     * 驗證唯一有資格的玩家選擇吃牌時，正確套用順子副露。
     */
    @Test
    fun `test chi success applies meld`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTile4 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 4))
        val handTile6 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 6))
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(handTile4, handTile6) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Chi(discardedTile.id, listOf(handTile4.id, handTile6.id)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val winner = newState.players.first { it.id == responderId }
        assertEquals(listOf<Tile>(Tile.Honor.North), winner.hand.tiles.map { it.tile })
        val meld = winner.hand.melds.single()
        assertEquals(MeldType.Chi, meld.type)
        assertEquals(setOf(handTile4, handTile6, discardedTile), meld.tiles.toSet())
        assertEquals(1, newState.currentPlayerIndex)
    }

    /**
     * 驗證明槓成立後套用副露、標記捨牌已被鳴走，並立即從保留牌區補摸嶺上牌。
     * `lastDrawn` 為嶺上牌、`actionHistory` 依序記錄 `Kan` → `Draw`，活牌牆縮減一張以補入保留牌區。
     */
    @Test
    fun `test open kan success applies meld and draws replacement tile from dead wall`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile3 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(handTile1, handTile2, handTile3)),
        )
        val rinshanTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            reservedWallTiles = completeRiichiReservedWall(rinshanTile),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
            components = riichiTableComponents(potPoints = 0),
        ).withFirstKanPhysicalWallLayout()
        fixtures.gameRepo.setTableState(table)

        val kanAction = GameAction.Kan(GameAction.KanType.OPEN_KAN, discardedTile.id, listOf(handTile1.id, handTile2.id, handTile3.id))
        val result = fixtures.useCase(gameId, responderId, kanAction)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertEquals(1, newState.currentPlayerIndex, "Turn should move to the player who claimed the meld.")
        assertEquals(TurnPhase.AwaitingAction, newState.turnPhase, "After the replacement draw the claimer acts as after a normal draw.")
        assertEquals(table.tileWall.remainingCount - 1, newState.tileWall.remainingCount)
        assertEquals(table.tileWall.getAllTiles().last(), newState.reservedWallTiles.last())
        assertEquals(1, newState.riichiWallProgress().completedSupplementalDrawCount)

        val winner = newState.players.first { it.id == responderId }
        val meld = winner.hand.melds.single()
        assertEquals(MeldType.OpenKan, meld.type)
        assertEquals(setOf(handTile1, handTile2, handTile3, discardedTile), meld.tiles.toSet())
        assertEquals(rinshanTile, winner.hand.lastDrawn, "Should have drawn a replacement tile from the dead wall, not the front of the wall.")
        assertEquals(
            expected = listOf(kanAction, GameAction.Draw),
            actual = winner.actionHistory.takeLast(2),
            message = "Kan must be recorded before Draw for rinshan kaihou detection to work.",
        )

        val newDiscarder = newState.players.first { it.id == discarderId }
        assertTrue(newDiscarder.discardPile.entries.last().isTaken, "The claimed discard should be marked as taken.")
        // 先呈現明槓成立（牌從牌河與手上移入副露），再呈現補牌與牌牆重排。
        val (claimed, drawn) = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).single()
        assertEquals(TileRegion.MELD, claimed.tableState.tileRegion(discardedTile.id))
        assertEquals(TileRegion.RESERVED, claimed.tableState.tileRegion(rinshanTile.id))
        assertEquals(TableStepEvent.ActionDeclared(responderId, kanAction), claimed.events.first())
        assertEquals(newState, drawn.tableState)
        assertEquals(TileRegion.DRAWN, drawn.tableState.tileRegion(rinshanTile.id))
        val rearranged = drawn.events.filterIsInstance<TableStepEvent.WallRearranged>().single()
        rearranged.phases.flatMap { it.moves }.forEach { move ->
            assertEquals(newState.physicalWallLayout?.placements?.get(move.tileId), move.destination)
        }
    }

    /** 驗證明槓無法完成補牌時原子失敗，不留下已成立副露或被取走的捨牌。 */
    @Test
    fun `test open kan with exhausted wall applies nothing`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTile3 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(handTile1, handTile2, handTile3)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            // tileWall 刻意不是空的——那是「河底不可明槓」的判定條件，跟這裡要測的「嶺上牌保留區
            // （reservedWallTiles，預設空清單）摸盡」是兩回事，tileWall 空的話這次明槓在走到補摸嶺上牌
            // 之前就會先被 RiichiLegalActionValidator 擋下，這個測試就測不到真正想驗證的情境。
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
            components = riichiTableComponents(potPoints = 0),
        )
        fixtures.gameRepo.setTableState(table)

        val kanAction = GameAction.Kan(GameAction.KanType.OPEN_KAN, discardedTile.id, listOf(handTile1.id, handTile2.id, handTile3.id))
        val before = checkNotNull(fixtures.gameRepo.peekGame(gameId))
        val result = fixtures.useCase(gameId, responderId, kanAction)

        assertTrue(result is Outcome.Error, "Expected Error but got $result")
        fixtures.gameRepo.assertExhaustedWallRecorded(before, result.error)
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val winner = newState.players.first { it.id == responderId }
        assertTrue(winner.hand.melds.isEmpty(), "The meld must not be applied when its supplemental draw fails.")
        assertTrue(newState.players.first { it.id == discarderId }.discardPile.entries.last().isTaken.not())
        assertEquals(0, newState.reservedWallTiles.size, "The rinshan reserve (reservedWallTiles) is what's actually exhausted here.")
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty())
    }

    /**
     * 驗證同時有玩家可以碰、也有玩家可以吃時，必須等待所有有資格的玩家都回應完畢才會結算，
     * 且結算時碰優先於吃：吃的那位玩家不會套用副露，回合交給碰牌的玩家。
     */
    @Test
    fun `test pon beats chi and resolution waits for all eligible responses`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        // 捨牌者的下家：可以吃（4萬、6萬）。
        val chiTile4 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 4))
        val chiTile6 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 6))
        val chiPlayerId = Uuid.random()
        val chiPlayer = FakeMahjongPlayerFactory.create(
            id = chiPlayerId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(chiTile4, chiTile6) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        // 另一位玩家：可以碰（兩張 5萬）
        val ponTile1 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val ponTile2 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val ponPlayerId = Uuid.random()
        val ponPlayer = FakeMahjongPlayerFactory.create(
            id = ponPlayerId,
            initialSeat = Wind.WEST,
            hand = Hand(tiles = listOf(ponTile1, ponTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val bystander = FakeMahjongPlayerFactory.create(id = Uuid.random(), initialSeat = Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, chiPlayer, ponPlayer, bystander),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(chiPlayerId, ponPlayerId), ronPlayerIds = setOf(chiPlayerId, ponPlayerId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        // 下家先回應吃：其他有資格者尚未回應，不應結算。
        val firstResult = fixtures.useCase(gameId, chiPlayerId, GameAction.Chi(discardedTile.id, listOf(chiTile4.id, chiTile6.id)))
        assertTrue(firstResult is Outcome.Success, "Expected Success but got $firstResult")
        val stateAfterChiResponse = fixtures.gameRepo.getTableState(gameId)!!
        assertNotNull(stateAfterChiResponse.pendingReaction, "Should still wait for the Pon-eligible player to respond.")
        assertEquals(0, stateAfterChiResponse.currentPlayerIndex, "Turn should not advance until resolution.")

        // 碰的玩家回應：資格齊全，開始結算，碰優先於吃
        val secondResult = fixtures.useCase(gameId, ponPlayerId, GameAction.Pon(discardedTile.id, listOf(ponTile1.id, ponTile2.id)))
        assertTrue(secondResult is Outcome.Success, "Expected Success but got $secondResult")
        val finalState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(finalState.pendingReaction)

        val finalChiPlayer = finalState.players.first { it.id == chiPlayerId }
        assertTrue(finalChiPlayer.hand.melds.isEmpty(), "The Chi response should not be applied since Pon takes priority.")
        assertEquals(listOf(chiTile4, chiTile6), finalChiPlayer.hand.tiles.take(2), "The Chi player's hand should remain untouched.")

        val finalPonPlayer = finalState.players.first { it.id == ponPlayerId }
        assertEquals(MeldType.Pon, finalPonPlayer.hand.melds.single().type)
        assertEquals(
            expected = finalState.players.indexOfFirst { it.id == ponPlayerId },
            actual = finalState.currentPlayerIndex,
            message = "Turn should go to the player who claimed the meld.",
        )
    }

    /**
     * 驗證已碰出兩組三元牌、再碰第三組（第 3 組副露）時，會觸發包牌責任並寫入碰牌玩家的規則狀態。
     */
    @Test
    fun `test pon triggers pao liability`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTiles = listOf(Tile.Honor.White, Tile.Honor.White).map { FakeIdentifiedTileFactory.create(it) }
        val dragonMelds = listOf(Tile.Honor.Red, Tile.Honor.Green).map { tile ->
            FakeMeldFactory.create(
                type = MeldType.Pon,
                tiles = List(3) { FakeIdentifiedTileFactory.create(tile) },
                sourceDirection = RelativeDirection.Across,
            )
        }
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = handTiles + FakeIdentifiedTileFactory.create(Tile.Honor.North), melds = dragonMelds),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, listOf(handTiles[0].id, handTiles[1].id)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val winner = newState.players.first { it.id == responderId }
        assertEquals(
            expected = RiichiPaoLiability(RiichiPaoYaku.Daisangen, newState.relativeDirectionOf(responderId, discarderId)),
            actual = winner.components[RiichiPlayerComponents.PAO_LIABILITY],
        )
    }

    /** 已碰出三組風牌、再明槓第四種風牌時，同樣寫入大四喜的包牌責任。 */
    @Test
    fun `test open kan of the fourth wind triggers pao liability`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val handTiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Honor.North) }
        val windMelds = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West).map { tile ->
            FakeMeldFactory.create(
                type = MeldType.Pon,
                tiles = List(3) { FakeIdentifiedTileFactory.create(tile) },
                sourceDirection = RelativeDirection.Across,
            )
        }
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = handTiles + FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)), melds = windMelds),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = emptySet(), id = Uuid.random()),
            reservedWallTiles = completeRiichiReservedWall(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))),
            components = riichiTableComponents(potPoints = 0),
        ).withFirstKanPhysicalWallLayout()
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Kan(GameAction.KanType.OPEN_KAN, discardedTile.id, handTiles.map { it.id }))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val claimer = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == responderId }
        assertEquals(RiichiPaoYaku.Daisuushii, claimer.components[RiichiPlayerComponents.PAO_LIABILITY]?.yaku)
    }

    /**
     * 驗證任何一次鳴牌都會讓場上所有仍在一發窗口內的玩家（不只鳴牌的當事人）一發失效。
     */
    @Test
    fun `test meld claim voids ippatsu for all affected players`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
            components = riichiDeclarationComponents(
                declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East),
                isIppatsu = true,
            ),
        )
        val responderHandTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responderHandTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(responderHandTile1, responderHandTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val bystanderId = Uuid.random()
        val bystander = FakeMahjongPlayerFactory.create(
            id = bystanderId,
            initialSeat = Wind.WEST,
            components = riichiDeclarationComponents(
                declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.South),
                isIppatsu = true,
            ),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder, bystander),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, listOf(responderHandTile1.id, responderHandTile2.id)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val newDiscarder = newState.players.first { it.id == discarderId }
        val newBystander = newState.players.first { it.id == bystanderId }
        assertEquals(false, newDiscarder.riichiDeclaration?.isIppatsu == true)
        assertEquals(false, newBystander.riichiDeclaration?.isIppatsu == true)
    }

    /**
     * 建立榮和結算測試共用的大三元聽牌。
     *
     * @return 中中、發發發、白白白、一二三萬、五五餅的十三張牌，等待紅中完成大三元。
     */
    private fun daisangenTiles() = listOf(
        Tile.Honor.Red, Tile.Honor.Red,
        Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
        Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
        Tile.Numeric(Tile.Suit.Character, 1),
        Tile.Numeric(Tile.Suit.Character, 2),
        Tile.Numeric(Tile.Suit.Character, 3),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Dot, 5),
    )

    /**
     * 驗證單獨榮和時：贏家獲得點數、放銃者失去對應點數、贏家的 actionHistory 記錄 Ron，
     * 反應視窗清除，且 currentPlayerIndex 維持不變（手牌到此結束，回合不像碰/吃/槓那樣交給贏家）。
     */
    @Test
    fun `test lone ron resolves with score deltas actionHistory and index unchanged`() = runTest {
        val fixtures = Fixtures(alwaysAbortAfterDiscardRegistry())
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val winner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            // 已經打過一輪牌，確保不是第一巡，避免誤觸天和/地和/人和疊加成雙倍役滿
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, winner),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val (result, captured) = fixtures.winPresentationHandoff.capturing(gameId) {
            fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))
        }

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertEquals(0, newState.currentPlayerIndex, "Ron ends the hand; currentPlayerIndex should stay untouched.")

        val newWinner = newState.players.first { it.id == responderId }
        assertEquals(32000, newWinner.score, "Non-dealer Ron on daisangen should be worth 32000 total.")
        assertEquals(GameAction.Ron(discardedTile.id), newWinner.actionHistory.last())

        val newDiscarder = newState.players.first { it.id == discarderId }
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(responderId))), newState.turnPhase)
        assertEquals(-32000, newDiscarder.score, "The sole discarder should pay the full amount.")
        assertEquals(assertNotNull(captured).settlement, fixtures.gameRepo.getGame(gameId)?.concludedWinSettlement, "The ron write keeps its settlement.")
        assertTrue(
            actual = newState.players.none { player -> player.actionHistory.any { it is GameAction.ExhaustiveDraw } },
            message = "A resolved Ron must take priority over the post-action abortive draw resolver.",
        )
        assertTrue(
            actual = fixtures.gameRepo.historyDrafts.none { (it.fact as? HistoryFact.ActionAccepted)?.action is GameAction.ExhaustiveDraw },
            message = "A winning reaction must not record an exhaustive draw action.",
        )

        val ronStep = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).single().single()
        assertEquals(listOf<TableStepEvent>(TableStepEvent.ActionDeclared(responderId, GameAction.Ron(discardedTile.id))), ronStep.events)
        assertEquals(TileRegion.DISCARD, ronStep.tableState.tileRegion(discardedTile.id), "Ron leaves the winning tile in the river.")
        val settled = fixtures.gameRepo.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.WinSettled>().single()
        assertEquals(setOf(responderId), settled.winDetails.map { it.playerId }.toSet())

        // 演出寫進交接槽而非直接發布，理由見 DeclareTsumoUseCaseTest 對應案例的 KDoc。
        assertTrue(fixtures.presentationPublisher.getPublishedWinCelebrations(gameId).isEmpty())
        val staged = assertNotNull(captured)
        assertEquals(setOf(responderId), staged.winnerPlayerIds)
        assertEquals(
            expected = listOf(newState.players.indexOfFirst { it.id == responderId }),
            actual = staged.celebration.winners.map { it.seatIndex },
        )
        assertEquals(discardedTile.id, staged.celebration.winningTileId)
        assertFalse(staged.celebration.isTsumo)
    }

    /** 展示理由解析器丟錯、或回傳的清單在複製時丟錯時，榮和照常成立，和牌演出仍交給局末接續，只是不帶展示理由。 */
    @Test
    fun `a failing celebration resolver still stages the ron without cues`() = runTest {
        var faults = 0
        val failingList = object : AbstractList<String>() {
            override val size: Int
                get() {
                    faults++
                    error("list failed")
                }

            override fun get(index: Int): String {
                faults++
                error("list failed")
            }
        }
        val resolvers = listOf(
            WinCelebrationCueResolver {
                faults++
                error("resolver failed")
            },
            WinCelebrationCueResolver { failingList },
        )
        resolvers.forEach { resolver ->
            faults = 0
            val registry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE).apply {
                register(WinCelebrationCueResolverDefinition(ruleModuleId = RiichiRuleModuleIds.RIICHI, resolver = resolver))
                freeze()
            }
            val fixtures = Fixtures(winCelebrationCueResolverRegistry = registry)
            val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
            val discarder = FakeMahjongPlayerFactory.create(id = discarderId, initialSeat = Wind.EAST, discardPile = FakeDiscardPile().discardTile(discardedTile))
            val winner = FakeMahjongPlayerFactory.create(
                id = responderId,
                initialSeat = Wind.SOUTH,
                hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
                discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
                components = riichiDeclarationComponents(),
            )
            fixtures.gameRepo.setTableState(
                state = FakeRiichiTableStateFactory.create(
                    id = gameId,
                    players = listOf(discarder, winner),
                    config = RiichiRuleConfig(),
                    currentPlayerIndex = 0,
                    pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
                ),
            )

            val (result, captured) = fixtures.winPresentationHandoff.capturing(gameId) {
                fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))
            }

            assertTrue(result is Outcome.Success, "Expected Success but got $result")
            val staged = assertNotNull(captured)
            assertEquals(setOf(responderId), staged.winnerPlayerIds)
            assertTrue(staged.celebration.winners.single().cueIds.isEmpty())
            assertEquals(1, faults, "The armed fault must run exactly once.")
        }
    }

    /**
     * 驗證同時有玩家可以榮和、碰、吃時，榮和優先於碰/吃：碰與吃皆不套用，贏家僅記錄榮和結算，
     * 回合不會交給任何人。
     */
    @Test
    fun `test ron beats simultaneously submitted pon and chi`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        // 捨牌者的下家：可以吃（4萬、6萬）。
        val chiTile4 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 4))
        val chiTile6 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 6))
        val chiPlayerId = Uuid.random()
        val chiPlayer = FakeMahjongPlayerFactory.create(
            id = chiPlayerId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(chiTile4, chiTile6) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        // 另一位玩家：可以碰（兩張 5萬）
        val ponTile1 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val ponTile2 = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 5))
        val ponPlayerId = Uuid.random()
        val ponPlayer = FakeMahjongPlayerFactory.create(
            id = ponPlayerId,
            initialSeat = Wind.WEST,
            hand = Hand(tiles = listOf(ponTile1, ponTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        // 第三位玩家：役牌白＋役牌發已成立，單騎聽 5萬，可榮和
        val ronPlayerId = Uuid.random()
        val ronPlayer = FakeMahjongPlayerFactory.create(
            id = ronPlayerId,
            initialSeat = Wind.NORTH,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7), Tile.Numeric(Tile.Suit.Bamboo, 8),
                    Tile.Numeric(Tile.Suit.Character, 5),
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
            // 已經打過一輪牌，確保不是第一巡，避免誤觸人和
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.North)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, chiPlayer, ponPlayer, ronPlayer),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(chiPlayerId, ponPlayerId, ronPlayerId), ronPlayerIds = setOf(chiPlayerId, ponPlayerId, ronPlayerId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        // 依序送出吃、碰：資格尚未齊全，不應結算
        val firstResult = fixtures.useCase(gameId, chiPlayerId, GameAction.Chi(discardedTile.id, listOf(chiTile4.id, chiTile6.id)))
        assertTrue(firstResult is Outcome.Success, "Expected Success but got $firstResult")
        val secondResult = fixtures.useCase(gameId, ponPlayerId, GameAction.Pon(discardedTile.id, listOf(ponTile1.id, ponTile2.id)))
        assertTrue(secondResult is Outcome.Success, "Expected Success but got $secondResult")
        val stateBeforeRon = fixtures.gameRepo.getTableState(gameId)!!
        assertNotNull(stateBeforeRon.pendingReaction, "Should still wait for the Ron-eligible player to respond.")

        // 榮和玩家最後回應：資格齊全，開始結算，榮和優先於碰/吃
        val thirdResult = fixtures.useCase(gameId, ronPlayerId, GameAction.Ron(discardedTile.id))
        assertTrue(thirdResult is Outcome.Success, "Expected Success but got $thirdResult")

        val finalState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(finalState.pendingReaction)
        assertEquals(0, finalState.currentPlayerIndex, "Ron ends the hand; currentPlayerIndex should stay untouched.")

        val finalChiPlayer = finalState.players.first { it.id == chiPlayerId }
        assertTrue(finalChiPlayer.hand.melds.isEmpty(), "The Chi response should not be applied since Ron takes priority.")
        assertEquals(listOf(chiTile4, chiTile6), finalChiPlayer.hand.tiles.take(2))

        val finalPonPlayer = finalState.players.first { it.id == ponPlayerId }
        assertTrue(finalPonPlayer.hand.melds.isEmpty(), "The Pon response should not be applied since Ron takes priority.")
        assertEquals(listOf(ponTile1, ponTile2), finalPonPlayer.hand.tiles.take(2))

        val finalRonPlayer = finalState.players.first { it.id == ronPlayerId }
        assertEquals(GameAction.Ron(discardedTile.id), finalRonPlayer.actionHistory.last())
    }

    /**
     * 驗證包牌成立且包牌責任者非放銃者本人時，放銃者與包牌責任者平分點數，其餘玩家分數不受影響。
     */
    @Test
    fun `test pao-ron splits payment between discarder and pao-liable player`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val paoPlayer = FakeMahjongPlayerFactory.create(id = Uuid.random(), initialSeat = Wind.EAST)
        val winner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            // 已經打過一輪牌，確保不是第一巡，避免誤觸天和/地和/人和疊加成雙倍役滿
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = ComponentSet.EMPTY.with(RiichiPlayerComponents.PAO_LIABILITY, RiichiPaoLiability(RiichiPaoYaku.Daisangen, RelativeDirection.Left)).merge(riichiDeclarationComponents()),
        )
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.WEST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val other = FakeMahjongPlayerFactory.create(id = Uuid.random(), initialSeat = Wind.NORTH)
        // paoPlayer 排在 winner 前一位（座位順序），故對 winner 而言方位為 Left，與上方宣告的包牌責任相符
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(paoPlayer, winner, discarder, other),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(32000, newState.players.first { it.id == responderId }.score)
        assertEquals(-16000, newState.players.first { it.id == discarderId }.score)
        assertEquals(-16000, newState.players.first { it.id == paoPlayer.id }.score)
        assertEquals(0, newState.players.first { it.id == other.id }.score, "Uninvolved players should be untouched.")
    }

    /**
     * 驗證雙人同時榮和（多家和）時：兩位贏家各自獨立結算分數與 actionHistory，放銃者的分數扣除
     * 兩者總和，且反應視窗要等到兩人都回應完畢才會結算。
     */
    @Test
    fun `test double ron settles both winners independently`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.WEST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val dealerWinnerId = Uuid.random()
        val dealerWinner = FakeMahjongPlayerFactory.create(
            id = dealerWinnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            // 已經打過一輪牌，確保不是第一巡，避免誤觸天和/地和/人和疊加成雙倍役滿
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val nonDealerWinner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, dealerWinner, nonDealerWinner),
            dealerPlayerId = dealerWinnerId,
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(dealerWinnerId, responderId), ronPlayerIds = setOf(dealerWinnerId, responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val firstResult = fixtures.useCase(gameId, dealerWinnerId, GameAction.Ron(discardedTile.id))
        assertTrue(firstResult is Outcome.Success, "Expected Success but got $firstResult")
        val stateAfterFirstRon = fixtures.gameRepo.getTableState(gameId)!!
        assertNotNull(stateAfterFirstRon.pendingReaction, "Should still wait for the other winner to respond.")

        val (secondResult, captured) = fixtures.winPresentationHandoff.capturing(gameId) {
            fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))
        }
        assertTrue(secondResult is Outcome.Success, "Expected Success but got $secondResult")

        val finalState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(finalState.pendingReaction)
        assertEquals(0, finalState.currentPlayerIndex, "Ron ends the hand; currentPlayerIndex should stay untouched.")

        val finalDealerWinner = finalState.players.first { it.id == dealerWinnerId }
        assertEquals(48000, finalDealerWinner.score, "Dealer Ron on daisangen should be worth 48000 total.")
        assertEquals(GameAction.Ron(discardedTile.id), finalDealerWinner.actionHistory.last())

        val finalNonDealerWinner = finalState.players.first { it.id == responderId }
        assertEquals(32000, finalNonDealerWinner.score, "Non-dealer Ron on daisangen should be worth 32000 total.")
        assertEquals(GameAction.Ron(discardedTile.id), finalNonDealerWinner.actionHistory.last())

        val finalDiscarder = finalState.players.first { it.id == discarderId }
        assertEquals(-80000, finalDiscarder.score, "The discarder should pay the sum of both winners' totals.")
        val settled = fixtures.gameRepo.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.WinSettled>().single()
        assertEquals(setOf(dealerWinnerId, responderId), settled.winDetails.map { it.playerId }.toSet())

        // 演出寫進交接槽而非直接發布，理由見 DeclareTsumoUseCaseTest 對應案例的 KDoc。
        val staged = assertNotNull(
            actual = captured,
            message = "Multi-ron winners should share one authoritative staged presentation.",
        )
        assertEquals(setOf(dealerWinnerId, responderId), staged.winnerPlayerIds)
        assertEquals(discardedTile.id, staged.celebration.winningTileId)
        assertFalse(staged.celebration.isTsumo)
        val dealerWinnerSeatIndex = finalState.players.indexOfFirst { it.id == dealerWinnerId }
        val nonDealerWinnerSeatIndex = finalState.players.indexOfFirst { it.id == responderId }
        assertEquals(
            expected = setOf(dealerWinnerSeatIndex, nonDealerWinnerSeatIndex),
            actual = staged.celebration.winners.map { it.seatIndex }.toSet(),
        )
    }

    /**
     * 驗證三人同時榮和時，三位贏家皆各自獨立結算，放銃者的分數扣除三者總和。
     */
    @Test
    fun `test triple ron settles all three winners independently`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.NORTH,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val dealerWinnerId = Uuid.random()
        val dealerWinner = FakeMahjongPlayerFactory.create(
            id = dealerWinnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val nonDealerWinner1 = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val nonDealerWinner2Id = Uuid.random()
        val nonDealerWinner2 = FakeMahjongPlayerFactory.create(
            id = nonDealerWinner2Id,
            initialSeat = Wind.WEST,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, dealerWinner, nonDealerWinner1, nonDealerWinner2),
            dealerPlayerId = dealerWinnerId,
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(
                discarderId = discarderId,
                tileId = discardedTile.id,
                eligiblePlayerIds = setOf(dealerWinnerId, responderId, nonDealerWinner2Id),
                ronPlayerIds = setOf(dealerWinnerId, responderId, nonDealerWinner2Id),
                id = Uuid.random(),
            ),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(gameId, dealerWinnerId, GameAction.Ron(discardedTile.id))
        fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))
        val stateBeforeLastRon = fixtures.gameRepo.getTableState(gameId)!!
        assertNotNull(stateBeforeLastRon.pendingReaction, "Should still wait for the third winner to respond.")

        val lastResult = fixtures.useCase(gameId, nonDealerWinner2Id, GameAction.Ron(discardedTile.id))
        assertTrue(lastResult is Outcome.Success, "Expected Success but got $lastResult")

        val finalState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(finalState.pendingReaction)

        assertEquals(48000, finalState.players.first { it.id == dealerWinnerId }.score)
        assertEquals(32000, finalState.players.first { it.id == responderId }.score)
        assertEquals(32000, finalState.players.first { it.id == nonDealerWinner2Id }.score)
        assertEquals(
            expected = -112000,
            actual = finalState.players.first { it.id == discarderId }.score,
            message = "The discarder should pay the sum of all three winners' totals.",
        )
    }

    /**
     * 驗證單一贏家榮和時正確收下場上所有立直棒。
     */
    @Test
    fun `test lone ron collects stick pot`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val winner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, winner),
            config = RiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 3000),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(
            expected = 32000 + 3000,
            actual = newState.players.first { it.id == responderId }.score,
            message = "Winner's score should include both the Ron total and the 3 sticks (1000 each).",
        )
        assertEquals(0, (newState.riichiPotPoints() / RIICHI_STICK_POINTS))
    }

    /**
     * 驗證多家和時供託由頭跳順位最近的贏家收下，不是所有贏家均分。
     */
    @Test
    fun `test multi-ron stick pot goes to the nearest winner only`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.WEST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val dealerWinnerId = Uuid.random()
        val dealerWinner = FakeMahjongPlayerFactory.create(
            id = dealerWinnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        val nonDealerWinner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        )
        // players 順序：discarder → dealerWinner → nonDealerWinner，故 dealerWinner 是離放銃者
        // 最近的下家（頭跳順位最前）
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, dealerWinner, nonDealerWinner),
            dealerPlayerId = dealerWinnerId,
            config = RiichiRuleConfig(),
            components = riichiTableComponents(potPoints = 2000),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(dealerWinnerId, responderId), ronPlayerIds = setOf(dealerWinnerId, responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(gameId, dealerWinnerId, GameAction.Ron(discardedTile.id))
        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val finalState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(
            expected = 48000 + 2000,
            actual = finalState.players.first { it.id == dealerWinnerId }.score,
            message = "The nearest winner (immediately after the discarder) should collect the sticks.",
        )
        assertEquals(
            expected = 32000,
            actual = finalState.players.first { it.id == responderId }.score,
            message = "The farther winner should not receive any of the stick pot.",
        )
        assertEquals(0, (finalState.riichiPotPoints() / RIICHI_STICK_POINTS))
    }

    /**
     * 驗證單一贏家榮和時由放銃者另外支付 本場數 × 300，其他玩家分數不變。
     */
    @Test
    fun `test lone ron collects combo bonus from the discarder`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        ).copy(score = 25000)
        val winner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val others = listOf(Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it).copy(score = 25000) }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, winner) + others,
            config = RiichiRuleConfig(),
            comboCount = 2,
            components = riichiTableComponents(potPoints = 0),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val scores = fixtures.gameRepo.getTableState(gameId)!!.players.associate { it.id to it.score }
        assertEquals(25000 + 32000 + 600, scores.getValue(responderId))
        assertEquals(25000 - 32000 - 600, scores.getValue(discarderId))
        others.forEach { assertEquals(25000, scores.getValue(it.id)) }
    }

    /**
     * 驗證多家和時本場與供託一樣，只由頭跳順位最近的贏家收取。放銃者支付兩位贏家的役種點數與一份本場。
     */
    @Test
    fun `test multi-ron combo bonus goes to the nearest winner only`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.WEST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        ).copy(score = 25000)
        val dealerWinnerId = Uuid.random()
        val dealerWinner = FakeMahjongPlayerFactory.create(
            id = dealerWinnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val nonDealerWinner = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = daisangenTiles().map { FakeIdentifiedTileFactory.create(it) }),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        // players 順序：discarder → dealerWinner → nonDealerWinner，故 dealerWinner 是離放銃者
        // 最近的下家（頭跳順位最前）
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, dealerWinner, nonDealerWinner),
            dealerPlayerId = dealerWinnerId,
            config = RiichiRuleConfig(),
            comboCount = 2,
            components = riichiTableComponents(potPoints = 0),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(dealerWinnerId, responderId), ronPlayerIds = setOf(dealerWinnerId, responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(gameId, dealerWinnerId, GameAction.Ron(discardedTile.id))
        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val scores = fixtures.gameRepo.getTableState(gameId)!!.players.associate { it.id to it.score }
        assertEquals(25000 + 48000 + 600, scores.getValue(dealerWinnerId))
        assertEquals(25000 + 32000, scores.getValue(responderId))
        assertEquals(25000 - 48000 - 32000 - 600, scores.getValue(discarderId))
    }

    /**
     * 驗證放過原本可以榮和的牌時，也會記錄同巡振聽（不只放過碰牌需要記錄）。
     */
    @Test
    fun `test pass on lone ron-eligible player records passed tile for furiten`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        // 役牌白＋役牌發已成立，單騎聽中，可榮和捨出的紅中
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                    Tile.Honor.Red,
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction, "Everyone eligible has responded, so the reaction window should close.")
        val updatedResponder = newState.players.first { it.id == responderId }
        assertTrue(
            actual = Tile.Honor.Red in updatedResponder.passedTilesInRound,
            message = "Passing on an available Ron should be recorded for same-go-around furiten (同巡振聽).",
        )
    }

    /**
     * 驗證立直中的玩家放過原本可以榮和的牌時，額外標記永久振聽（見
     * [MahjongRuleModule.onPlayerDeclinedWin] KDoc）——手牌結構跟
     * `test pass on lone ron-eligible player records passed tile for furiten` 相同，只是
     * 玩家宣告組件改成已立直。
     */
    @Test
    fun `test pass on lone ron-eligible riichi player marks permanent furiten`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val responder = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                    Tile.Honor.Red,
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
            components = riichiDeclarationComponents(declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val updatedResponder = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == responderId }
        assertTrue(
            actual = updatedResponder.components[RiichiPlayerComponents.PERMANENT_FURITEN] != null,
            message = "Passing on an available Ron while riichi-locked should mark permanent furiten.",
        )
    }

    /**
     * 立直者先放過榮和而永久振聽、之後已沒有任何合法動作。其他玩家再碰牌時，視窗照常裁定成碰牌，
     * 不因重新檢查那筆過牌而中止對局。
     */
    @Test
    fun `test riichi player passing ron before another player pons still resolves the pon`() = runTest {
        val fixtures = Fixtures()
        val ponPlayerId = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val riichiPlayer = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                    Tile.Honor.Red,
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
            components = riichiDeclarationComponents(declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)),
        )
        val ponTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val ponTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val ponPlayer = FakeMahjongPlayerFactory.create(
            id = ponPlayerId,
            initialSeat = Wind.WEST,
            hand = Hand(tiles = listOf(ponTile1, ponTile2) + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, riichiPlayer, ponPlayer),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId, ponPlayerId), ronPlayerIds = setOf(responderId, ponPlayerId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val passResult = fixtures.useCase(gameId, responderId, GameAction.Pass)
        val ponResult = fixtures.useCase(gameId, ponPlayerId, GameAction.Pon(discardedTile.id, listOf(ponTile1.id, ponTile2.id)))

        assertTrue(passResult is Outcome.Success, "Expected Success but got $passResult")
        assertTrue(ponResult is Outcome.Success, "Expected Success but got $ponResult")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertNull(newState.pendingReaction)
        assertEquals(MeldType.Pon, newState.players.first { it.id == ponPlayerId }.hand.melds.single().type)
        assertTrue(newState.players.first { it.id == responderId }.components[RiichiPlayerComponents.PERMANENT_FURITEN] != null, "The riichi player who passed on Ron stays permanently furiten.")
    }

    /**
     * 驗證玩家先前打過等待牌而振聽時，重新驗證合法動作會拒絕榮和，回傳 [GameError.IllegalAction]。
     */
    @Test
    fun `test furiten blocks ron via re-validated legal actions`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        // 役牌白＋役牌發已成立，單騎聽中；但自己先前已經打過一張中，屬於振聽
        val furitenPlayer = FakeMahjongPlayerFactory.create(
            id = responderId,
            initialSeat = Wind.SOUTH,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                    Tile.Honor.Red,
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
            discardPile = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.Red)),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, furitenPlayer),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Ron(discardedTile.id))

        assertTrue(result is Outcome.Error, "Furiten should block Ron even though the hand is otherwise complete.")
        assertEquals(GameError.IllegalAction(responderId, gameId, GameAction.Ron(discardedTile.id)), result.error)
    }

    /**
     * 驗證對局不存在時回傳 [GameError.GameNotFound]。
     */
    @Test
    fun `test respond fails when game not found`() = runTest {
        val fixtures = Fixtures()

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.GameNotFound(gameId), result.error)
    }

    /**
     * 驗證發起請求的玩家不在該對局中時回傳 [GameError.PlayerNotInGame]。
     */
    @Test
    fun `test respond fails when player not in game`() = runTest {
        val fixtures = Fixtures()
        val discarder = FakeMahjongPlayerFactory.create(id = discarderId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(discarder))
        fixtures.gameRepo.setTableState(table)
        val strangerId = Uuid.random()

        val result = fixtures.useCase(gameId, strangerId, GameAction.Pass)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.PlayerNotInGame(strangerId, gameId), result.error)
    }

    /**
     * 驗證目前沒有反應視窗時回傳 [GameError.IllegalAction]。
     */
    @Test
    fun `test respond fails when there is no pending reaction`() = runTest {
        val fixtures = Fixtures()
        val discarder = FakeMahjongPlayerFactory.create(id = discarderId, initialSeat = Wind.EAST)
        val responder = FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(discarder, responder), pendingReaction = null)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.IllegalAction(responderId, gameId, GameAction.Pass), result.error)
    }

    /**
     * 驗證玩家不在本次反應視窗的資格名單中時回傳 [GameError.IllegalAction]。
     */
    @Test
    fun `test respond fails when player is not eligible`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val ineligiblePlayerId = Uuid.random()
        val ineligiblePlayer = FakeMahjongPlayerFactory.create(id = ineligiblePlayerId, initialSeat = Wind.SOUTH)
        val eligiblePlayer = FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.WEST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, ineligiblePlayer, eligiblePlayer),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, ineligiblePlayerId, GameAction.Pass)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.IllegalAction(ineligiblePlayerId, gameId, GameAction.Pass), result.error)
    }

    /**
     * 驗證玩家已經回應過一次後，不能再次回應。
     */
    @Test
    fun `test respond fails when player has already responded`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        val otherEligibleId = Uuid.random()
        val responder = FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.SOUTH)
        val otherEligible = FakeMahjongPlayerFactory.create(id = otherEligibleId, initialSeat = Wind.WEST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder, otherEligible),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(
                discarderId = discarderId,
                tileId = discardedTile.id,
                eligiblePlayerIds = setOf(responderId, otherEligibleId),
                responses = mapOf(responderId to GameAction.Pass),
                ronPlayerIds = setOf(responderId, otherEligibleId),
                id = Uuid.random(),
            ),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.IllegalAction(responderId, gameId, GameAction.Pass), result.error)
    }

    /**
     * 驗證回應的動作不在目前合法動作清單中時（例如玩家手牌根本無法組成該副露）回傳 [GameError.IllegalAction]。
     */
    @Test
    fun `test respond fails when action is not actually legal`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        )
        // 手牌沒有任何白板，無法碰
        val responder = FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, responder),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, emptyList()))

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.IllegalAction(responderId, gameId, GameAction.Pon(discardedTile.id, emptyList())), result.error)
    }

    /** 頭跳只在宣告者中取最近一家：最近的南家不和時，西家可以榮和。 */
    @Test
    fun `head bump lets the next player win when the nearest one passes`() = runTest {
        val fixtures = Fixtures()
        val table = openMultiRonWindow(fixtures, policy(RonResolution.NEAREST_WINNER, RonResolution.NEAREST_WINNER))
        assertEquals(setOf(table.southId, table.westId), assertNotNull(fixtures.gameRepo.getTableState(gameId)?.pendingReaction).ronPlayerIds)

        fixtures.useCase(gameId, table.southId, GameAction.Pass)
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty(), "A response that waits for others is not presented.")
        val result = fixtures.useCase(gameId, table.westId, GameAction.Ron(table.discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(table.westId))), fixtures.gameRepo.getTableState(gameId)!!.turnPhase)
    }

    /** 兩家都宣告時，頭跳只讓最近的南家和牌。 */
    @Test
    fun `head bump keeps only the nearest declaring player`() = runTest {
        val fixtures = Fixtures()
        val table = openMultiRonWindow(fixtures, policy(RonResolution.NEAREST_WINNER, RonResolution.NEAREST_WINNER))

        fixtures.useCase(gameId, table.westId, GameAction.Ron(table.discardedTile.id))
        fixtures.useCase(gameId, table.southId, GameAction.Ron(table.discardedTile.id))

        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(table.southId))), fixtures.gameRepo.getTableState(gameId)!!.turnPhase)
    }

    /** 三家能和但只有兩家宣告時，人數以宣告計算，套用雙響設定而不是三響設定。 */
    @Test
    fun `two declarations out of three eligible players use the double ron setting`() = runTest {
        val fixtures = Fixtures()
        val table = openMultiRonWindow(fixtures, policy(RonResolution.ALL_WINNERS, RonResolution.ABORTIVE_DRAW), withNorthWinner = true)
        val northId = assertNotNull(table.northId)
        assertEquals(setOf(table.southId, table.westId, northId), assertNotNull(fixtures.gameRepo.getTableState(gameId)?.pendingReaction).ronPlayerIds)

        fixtures.useCase(gameId, table.southId, GameAction.Ron(table.discardedTile.id))
        fixtures.useCase(gameId, northId, GameAction.Pass)
        fixtures.useCase(gameId, table.westId, GameAction.Ron(table.discardedTile.id))

        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(table.southId, table.westId))), fixtures.gameRepo.getTableState(gameId)!!.turnPhase)
    }

    /** 雙響設定為流局時，兩家都宣告後才流局：不結算點數，記錄流局，沒有和牌演出。 */
    @Test
    fun `an abortive double ron policy ends the round after both declarations`() = runTest {
        val fixtures = Fixtures()
        val table = openMultiRonWindow(fixtures, policy(RonResolution.ABORTIVE_DRAW, RonResolution.ABORTIVE_DRAW))
        val scoresBefore = fixtures.gameRepo.getTableState(gameId)!!.players.map { it.score }

        fixtures.useCase(gameId, table.southId, GameAction.Ron(table.discardedTile.id))
        assertNotNull(fixtures.gameRepo.getTableState(gameId)?.pendingReaction)
        val (result, staged) = fixtures.winPresentationHandoff.capturing(gameId) {
            fixtures.useCase(gameId, table.westId, GameAction.Ron(table.discardedTile.id))
        }

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val abort = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.DoubleRonAbort)
        assertEquals(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.DoubleRonAbort)), newState.turnPhase)
        assertEquals(scoresBefore, newState.players.map { it.score })
        assertEquals(abort, fixtures.gameRepo.historyDrafts.mapNotNull { (it.fact as? HistoryFact.ActionAccepted)?.action }.last())
        assertNull(staged)
    }

    /** 雙響設定為流局時，只要一家選擇不和，另一家就照常榮和。 */
    @Test
    fun `a single declaration wins under an abortive double ron policy`() = runTest {
        val fixtures = Fixtures()
        val table = openMultiRonWindow(fixtures, policy(RonResolution.ABORTIVE_DRAW, RonResolution.ABORTIVE_DRAW))

        fixtures.useCase(gameId, table.southId, GameAction.Pass)
        fixtures.useCase(gameId, table.westId, GameAction.Ron(table.discardedTile.id))

        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(table.westId))), fixtures.gameRepo.getTableState(gameId)!!.turnPhase)
    }

    /**
     * 多家榮和測試的座位與捨牌。
     *
     * @property southId 放銃者下家、單騎聽紅中的南家。
     * @property westId 雙碰聽東與紅中的西家。
     * @property northId 單騎聽紅中的北家。沒有安排時為 null。
     * @property discardedTile 東家打出的紅中。
     */
    private data class MultiRonTable(val southId: Uuid, val westId: Uuid, val northId: Uuid?, val discardedTile: IdentifiedTile)

    /**
     * 東家打出紅中，南家與西家（可選北家）都能榮和，並以正式的開窗邏輯開啟反應視窗。
     *
     * @param fixtures 測試替身。
     * @param multiRonPolicy 一炮多響設定。
     * @param withNorthWinner 是否讓北家也能榮和。
     * @return 座位與捨牌。
     */
    private suspend fun openMultiRonWindow(fixtures: Fixtures, multiRonPolicy: MultiRonPolicy, withNorthWinner: Boolean = false): MultiRonTable {
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        ).copy(score = 25000)
        val south = FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.SOUTH, hand = redTankiHand()).copy(score = 25000)
        val west = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.WEST,
            hand = Hand(
                tiles = listOf(
                    Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
                    Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
                    Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
                    Tile.Honor.East, Tile.Honor.East, Tile.Honor.Red, Tile.Honor.Red,
                ).map { FakeIdentifiedTileFactory.create(it) },
            ),
        ).copy(score = 25000)
        val north = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.NORTH,
            hand = if (withNorthWinner) redTankiHand() else Hand(),
        ).copy(score = 25000)
        val config = RiichiRuleConfig(multiRonPolicy = multiRonPolicy)
        val beforeReaction = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, south, west, north),
            config = config,
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(
            state = DiscardReactionResolver.resolve(
                stateAfterDiscard = beforeReaction,
                module = fixtures.moduleRegistry.getModule(config),
                discarderId = discarderId,
                discardedTile = discardedTile,
                ids = IdSource.RANDOM,
            ),
        )
        return MultiRonTable(south.id, west.id, north.id.takeIf { withNorthWinner }, discardedTile)
    }

    /**
     * 建立白板與發財各一組刻子、兩組順子，單騎聽紅中的手牌。
     *
     * @return 十三張手牌。
     */
    private fun redTankiHand() = Hand(
        tiles = listOf(
            Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
            Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
            Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
            Tile.Numeric(Tile.Suit.Bamboo, 5), Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7),
            Tile.Honor.Red,
        ).map { FakeIdentifiedTileFactory.create(it) },
    )

    /**
     * 建立一炮多響設定。
     *
     * @param double 雙響時的處理。
     * @param triple 三響時的處理。
     * @return 設定。
     */
    private fun policy(double: RonResolution, triple: RonResolution) = MultiRonPolicy(doubleRonResolution = double, tripleRonResolution = triple)

    /** 反應視窗結束且沒有人榮和時，捨牌記入打牌者以外每位玩家的放過清單，包含沒被詢問的玩家。 */
    @Test
    fun `closing the reaction window without a ron records the discard for every other player`() = runTest {
        val fixtures = Fixtures()
        val bystanderId = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    id = discarderId,
                    initialSeat = Wind.EAST,
                    discardPile = FakeDiscardPile().discardTile(discardedTile),
                ),
                FakeMahjongPlayerFactory.create(
                    id = responderId,
                    initialSeat = Wind.SOUTH,
                    hand = Hand(tiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.White) } + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
                ),
                FakeMahjongPlayerFactory.create(id = bystanderId, initialSeat = Wind.WEST),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pass)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val players = fixtures.gameRepo.getTableState(gameId)!!.players.associateBy { it.id }
        assertEquals(setOf(Tile.Honor.White), players.getValue(responderId).passedTilesInRound)
        assertEquals(setOf(Tile.Honor.White), players.getValue(bystanderId).passedTilesInRound)
        assertEquals(emptySet(), players.getValue(discarderId).passedTilesInRound)
    }

    /** 鳴牌成立時清除鳴牌者的放過清單，其他玩家仍記入這張捨牌。 */
    @Test
    fun `claiming a discard clears the passed tiles of the claiming player`() = runTest {
        val fixtures = Fixtures()
        val bystanderId = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val handTiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    id = discarderId,
                    initialSeat = Wind.EAST,
                    discardPile = FakeDiscardPile().discardTile(discardedTile),
                ),
                FakeMahjongPlayerFactory.create(
                    id = responderId,
                    initialSeat = Wind.SOUTH,
                    hand = Hand(tiles = handTiles + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
                ).addPassedTile(Tile.Honor.North),
                FakeMahjongPlayerFactory.create(id = bystanderId, initialSeat = Wind.WEST),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, handTiles.map { it.id }))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val players = fixtures.gameRepo.getTableState(gameId)!!.players.associateBy { it.id }
        assertEquals(emptySet(), players.getValue(responderId).passedTilesInRound, "Calling should clear the passed tiles.")
        assertEquals(setOf(Tile.Honor.White), players.getValue(bystanderId).passedTilesInRound)
    }

    /**
     * 鳴牌前放過的和牌張不會讓鳴牌後的捨牌分析顯示同巡振聽：碰白前放過北，碰後打出 9 萬即單騎聽北，
     * 分析應列出北為聽牌且沒有振聽狀態。
     */
    @Test
    fun `discard analysis after claiming does not report temporary furiten from earlier passes`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val ponTiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val nineCharacter = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9))
        val remainingTiles = listOf(
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Dot, 5),
            Tile.Numeric(Tile.Suit.Dot, 6),
            Tile.Numeric(Tile.Suit.Dot, 7),
            Tile.Numeric(Tile.Suit.Bamboo, 6),
            Tile.Numeric(Tile.Suit.Bamboo, 7),
            Tile.Numeric(Tile.Suit.Bamboo, 8),
            Tile.Honor.North,
        ).map(FakeIdentifiedTileFactory::create)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    id = discarderId,
                    initialSeat = Wind.EAST,
                    discardPile = FakeDiscardPile().discardTile(discardedTile),
                ),
                FakeMahjongPlayerFactory.create(
                    id = responderId,
                    initialSeat = Wind.SOUTH,
                    hand = Hand(tiles = ponTiles + remainingTiles + nineCharacter),
                    components = riichiDeclarationComponents(),
                ).addPassedTile(Tile.Honor.North),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Pon(discardedTile.id, ponTiles.map { it.id }))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val claimer = newState.players.first { it.id == responderId }
        val analyzer = assertNotNull(fixtures.moduleRegistry.getModule(newState.config).createDiscardReadinessAnalyzer())
        val visibleTiles = newState.toSnapshot(setOf(claimer.id)).visibleTiles(RiichiTileInterpretationPolicy)
        val analysis = analyzer.analyze(tableState = newState, player = claimer, visibleTiles = visibleTiles).single { it.discardTileId == nineCharacter.id }
        assertEquals(listOf(Tile.Honor.North), analysis.waitingTiles.map { it.tile })
        assertNull(analysis.statusIndicatorId, "Passes before the claim should not show as temporary furiten after it.")
    }

    /** 驗證捨牌反應直接送入目前不支援的擴充動作時，會拒絕且不改變桌況或歷史。 */
    @Test
    fun `unsupported extension reaction is rejected without side effects`() = runTest {
        val fixtures = Fixtures()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(
                    id = discarderId,
                    initialSeat = Wind.EAST,
                    discardPile = FakeDiscardPile().discardTile(discardedTile),
                ),
                FakeMahjongPlayerFactory.create(id = responderId, initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(responderId), ronPlayerIds = setOf(responderId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, responderId, GameAction.Extension(TestReactionAction))

        assertEquals(
            expected = Outcome.Error(GameError.IllegalAction(responderId, gameId, GameAction.Extension(TestReactionAction))),
            actual = result,
        )
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
        assertTrue(fixtures.gameRepo.historyDrafts.isEmpty())
    }

    /** 反應測試用的擴充動作。 */
    private data object TestReactionAction : ExtensionGameAction {
        override val id: String = "test:reaction"
    }
}
