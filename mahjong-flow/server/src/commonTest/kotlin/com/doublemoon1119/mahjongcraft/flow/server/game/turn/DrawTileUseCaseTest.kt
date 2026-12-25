package com.doublemoon1119.mahjongcraft.flow.server.game.turn

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAsSingleWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.round.assertExhaustedWallRecorded
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.tileRegion
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [DrawTileUseCase] 的單元測試類別。
 *
 * 驗證摸牌的業務邏輯，包含回合驗證、牌山狀態更新，以及快照與事件的同步行為。
 */
class DrawTileUseCaseTest {

    private val gameId = Uuid.random()
    private val currentPlayerId = Uuid.random()
    private val otherPlayerId = Uuid.random()

    private class Fixtures {
        val gameRepo = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val resolvers = RuleDecisionResolverRegistry()
        val presentationPublisher = FakeGamePresentationPublisher()
        val useCase = DrawTileUseCase(gameRepo, moduleRegistry, resolvers, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
    }

    private val drawnTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))

    /**
     * 驗證輪到該玩家時，摸牌成功並正確更新手牌、牌山與放過清單。
     *
     * 以目前的遊戲為預期遊戲執行，確認命令只寫入這一局一次（AI 命令的條件式提交契約）。
     */
    @Test
    fun `test draw tile updates hand and wall and clears passed tiles`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
            .copy(passedTilesInRound = setOf(Tile.Honor.East))
        val otherPlayer = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer, otherPlayer),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
            physicalWallLayout = TileWallPhysicalLayout(
                placements = mapOf(drawnTile.id to TileWallPlacement(TileWallPosition(0, 0, 0))),
            ),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.gameRepo.runAsSingleWrite(gameId) { fixtures.useCase(gameId, currentPlayerId) }

        assertTrue(result is Outcome.Success, "Expected Success but got $result")

        val newState = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(newState)
        val updatedPlayer = newState.players.first { it.id == currentPlayerId }
        assertEquals(drawnTile, updatedPlayer.hand.lastDrawn)
        assertEquals(emptySet(), updatedPlayer.passedTilesInRound, "Passed tiles should be cleared on draw.")
        assertTrue(updatedPlayer.actionHistory.last() is GameAction.Draw)
        assertEquals(TurnPhase.AwaitingAction, newState.turnPhase)
        assertEquals(0, newState.tileWall.remainingCount)
        assertEquals(emptyMap(), newState.physicalWallLayout?.placements)
    }

    /**
     * 驗證已立直且仍有一發資格的玩家摸牌後，一發資格仍然保留，摸到和牌張時可以自摸一發。
     */
    @Test
    fun `test draw tile keeps ippatsu for a riichi player`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(
            id = currentPlayerId,
            initialSeat = Wind.EAST,
            components = riichiDeclarationComponents(
                declarationTile = FakeIdentifiedTileFactory.create(Tile.Honor.East),
                isIppatsu = true,
            ),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, currentPlayerId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val updatedPlayer = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == currentPlayerId }
        val riichiState = checkNotNull(updatedPlayer.riichiDeclaration)
        assertEquals(true, riichiState.isIppatsu, "The first draw after riichi is still within the ippatsu window.")
        assertNotNull(riichiState, "Riichi itself should remain in effect.")
    }

    /**
     * 驗證摸牌後會觸發平台呈現層，帶上正確的座位 index、摸牌前立牌張數與摸到的牌。
     */
    @Test
    fun `test draw tile publishes tile drawn presentation`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
            .copy(hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.South))))
        val otherPlayer = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer, otherPlayer),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)
        fixtures.gameRepo.setGame(checkNotNull(fixtures.gameRepo.getGame(gameId)).copy(openingGeneration = 4L))

        fixtures.useCase(gameId, currentPlayerId)

        val step = fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).single().single()
        assertEquals(fixtures.gameRepo.getTableState(gameId), step.tableState)
        assertEquals(checkNotNull(fixtures.gameRepo.getGame(gameId)).matchId, fixtures.presentationPublisher.getPresentedMatches(gameId).single().matchId)
        assertEquals(4L, fixtures.presentationPublisher.getPresentedOpenings(gameId).single().openingGeneration)
        assertEquals(TileRegion.WALL, table.tileRegion(drawnTile.id))
        assertEquals(TileRegion.DRAWN, step.tableState.tileRegion(drawnTile.id))
    }

    /**
     * 驗證對局不存在時回傳 [GameError.GameNotFound]。
     */
    @Test
    fun `test draw tile fails when game not found`() = runTest {
        val fixtures = Fixtures()

        val result = fixtures.useCase(gameId, currentPlayerId)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.GameNotFound(gameId), result.error)
    }

    /**
     * 驗證發起請求的玩家不在該對局中時回傳 [GameError.PlayerNotInGame]。
     */
    @Test
    fun `test draw tile fails when player not in game`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer),
            tileWall = TileWall(listOf(drawnTile)),
        )
        fixtures.gameRepo.setTableState(table)
        val strangerId = Uuid.random()

        val result = fixtures.useCase(gameId, strangerId)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.PlayerNotInGame(strangerId, gameId), result.error)
    }

    /**
     * 驗證非當前回合玩家嘗試摸牌時回傳 [GameError.NotPlayersTurn]。
     */
    @Test
    fun `test draw tile fails when not players turn`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
        val otherPlayer = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer, otherPlayer),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, otherPlayerId)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.NotPlayersTurn(otherPlayerId, gameId), result.error)
    }

    /**
     * 驗證玩家已持有尚未捨棄的摸牌時，再次摸牌應回傳 [GameError.IllegalAction]。
     */
    @Test
    fun `test draw tile fails when player already has a pending drawn tile`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(
            id = currentPlayerId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = drawnTile),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2)))),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, currentPlayerId)

        assertTrue(result is Outcome.Error)
        assertEquals(
            expected = GameError.IllegalAction(currentPlayerId, gameId, GameAction.Draw),
            actual = result.error,
        )
    }

    /**
     * 驗證有人正在決定是否回應捨牌、搶槓，或目前玩家剛碰完牌時，摸牌被拒絕且桌況不變。
     * 用例自己檢查時機，不依賴呼叫端。
     */
    @Test
    fun `test draw tile fails while a reaction is pending or right after a call`() = runTest {
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
        val otherPlayer = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        val base = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer, otherPlayer),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        val discarded = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))
        val states = listOf(
            base.copy(turnPhase = TurnPhase.AwaitingDiscardReaction(PendingReaction(currentPlayerId, discarded.id, setOf(otherPlayerId), ronPlayerIds = setOf(otherPlayerId), id = Uuid.random()))),
            base.copy(
                turnPhase = TurnPhase.AwaitingRobbingReaction(
                    reaction = PendingRobbingReaction(
                        declarerId = otherPlayerId,
                        declaredAction = GameAction.Kan(GameAction.KanType.ADDED_KAN, discarded.id, emptyList()),
                        robbedTile = discarded,
                        eligiblePlayerIds = setOf(currentPlayerId),
                        id = Uuid.random(),
                    ),
                ),
            ),
            base.copy(players = listOf(currentPlayer.recordAction(GameAction.Pon(discarded.id, emptyList())), otherPlayer), turnPhase = TurnPhase.AwaitingDiscard),
        )

        states.forEach { state ->
            val fixtures = Fixtures()
            fixtures.gameRepo.setTableState(state)

            val result = fixtures.useCase(gameId, currentPlayerId)

            assertEquals(Outcome.Error(GameError.IllegalAction(currentPlayerId, gameId, GameAction.Draw)), result)
            assertEquals(state, fixtures.gameRepo.getTableState(gameId))
        }
    }

    /**
     * 驗證牌山已摸盡時回傳 [GameError.WallExhausted]。
     */
    @Test
    fun `test draw tile fails when wall is exhausted`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer),
            tileWall = TileWall(emptyList()),
        )
        fixtures.gameRepo.setTableState(table)

        val before = checkNotNull(fixtures.gameRepo.peekGame(gameId))
        val result = fixtures.useCase(gameId, currentPlayerId)

        assertTrue(result is Outcome.Error)
        fixtures.gameRepo.assertExhaustedWallRecorded(before, result.error)
    }

    /** 規則在摸牌前要先請玩家選擇，而選擇視窗還沒開啟時，拒絕摸牌且不改變桌況。 */
    @Test
    fun `a draw waits for the rule decision that is about to open`() = runTest {
        val fixtures = Fixtures()
        fixtures.resolvers.register(AskBeforeDrawResolver)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, currentPlayerId)

        assertEquals(Outcome.Error(GameError.IllegalAction(currentPlayerId, gameId, GameAction.Draw)), result)
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    /** 在下一次摸牌前請第一位玩家確認。 */
    private object AskBeforeDrawResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun begin(
            timing: RuleDecisionTiming,
            tableState: TableState,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionStep? = RuleDecisionStep("test:before_draw", 0, mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation))
            .takeIf { timing == RuleDecisionTiming.DRAW_FOLLOW_UP && tableState.turnPhase == TurnPhase.AwaitingDraw }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }
}
