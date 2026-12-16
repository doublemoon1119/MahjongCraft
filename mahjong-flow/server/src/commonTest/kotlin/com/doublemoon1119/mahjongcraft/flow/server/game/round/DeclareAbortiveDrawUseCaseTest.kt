package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAsSingleWrite
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [DeclareAbortiveDrawUseCase] 的九種九牌單元測試類別。
 *
 * 驗證九種九牌宣告的合法性驗證（第一巡、么九牌種類數）、途中流局的結算行為
 * （莊家固定連莊、不結算任何點數、`ExhaustiveDraw` 記錄進全員的 `actionHistory`），
 * 以及快照與事件的同步行為。
 */
class DeclareAbortiveDrawUseCaseTest {

    /** 受測對局識別碼。 */
    private val gameId = Uuid.random()

    /** 宣告九種九牌的玩家識別碼。 */
    private val playerId = Uuid.random()

    /**
     * 九種九牌宣告共用的測試環境。
     *
     * @property gameRepo 保存權威對局的測試倉庫。
     * @property moduleRegistry 已註冊內建規則的中心。
     * @property presentationPublisher 記錄預備與流局呈現的發布替身。
     * @property useCase 受測宣告用例。
     */
    private class Fixtures {
        val gameRepo = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val presentationPublisher = FakeGamePresentationPublisher()
        val useCase = DeclareAbortiveDrawUseCase(gameRepo, moduleRegistry, presentationPublisher, ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry))

        /** 依正式可見性規則，回傳 [observerId] 目前看到的 [gameId] 桌況。 */
        fun viewOf(gameId: Uuid, observerId: Uuid): TableStateSnapshot = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
            .snapshotFor(checkNotNull(gameRepo.peekGame(gameId)), observerId)
    }

    // 手牌（13 張，含 8 種么九牌 + 5 張非么九牌），供九種九牌測試共用
    private fun standingTiles() = listOf(
        Tile.Numeric(Tile.Suit.Character, 1),
        Tile.Numeric(Tile.Suit.Character, 9),
        Tile.Numeric(Tile.Suit.Dot, 1),
        Tile.Numeric(Tile.Suit.Dot, 9),
        Tile.Numeric(Tile.Suit.Bamboo, 1),
        Tile.Numeric(Tile.Suit.Bamboo, 9),
        Tile.Honor.East,
        Tile.Honor.South,
        Tile.Numeric(Tile.Suit.Character, 4),
        Tile.Numeric(Tile.Suit.Character, 5),
        Tile.Numeric(Tile.Suit.Dot, 4),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Bamboo, 4),
    )

    // 摸到第 9 種么九牌，合計達成九種九牌門檻
    private val ninthYaochuuTile = FakeIdentifiedTileFactory.create(Tile.Honor.West)

    // 摸到非么九牌，合計只有 8 種么九牌，未達門檻
    private val nonYaochuuTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))

    /**
     * 將指定摸牌加入共用的十三張立牌。
     *
     * @param drawnTile 本次摸到的實體牌。
     * @return 保留獨立摸牌欄位的手牌。
     */
    private fun handWithDrawnTile(drawnTile: IdentifiedTile): Hand = FakeHandFactory.create(standingTiles()).copy(lastDrawn = drawnTile)

    /**
     * 驗證成立九種九牌時：全員 `actionHistory` 皆記錄 `ExhaustiveDraw(KyuushuKyuuhai)`、
     * 分數皆不變（途中流局不結算任何點數）。
     *
     * 以目前的遊戲為預期遊戲執行，確認命令只寫入這一局一次（AI 命令的條件式提交契約）。
     */
    @Test
    fun `test declare kyuushu kyuuhai records ExhaustiveDraw for all players and does not change scores`() = runTest {
        val fixtures = Fixtures()
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = handWithDrawnTile(ninthYaochuuTile),
            discardPile = RiichiDiscardPile(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map {
            FakeMahjongPlayerFactory.create(initialSeat = it, discardPile = RiichiDiscardPile()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(declarer) + others,
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.gameRepo.runAsSingleWrite(gameId) { fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai) }

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val expectedAction = GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai)
        newState.players.forEach { player ->
            assertEquals(expectedAction, player.actionHistory.last(), "Every player should have ExhaustiveDraw recorded, not just the declarer.")
            assertEquals(25000, player.score, "Kyuushu kyuuhai is an abortive draw and should not exchange any points.")
        }
    }

    /** 九種九牌成立後，宣告者包含摸牌在內的 14 張手牌對其他觀察者公開。 */
    @Test
    fun `test declare kyuushu kyuuhai reveals the declarer hand to other observers`() = runTest {
        val fixtures = Fixtures()
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = handWithDrawnTile(ninthYaochuuTile),
            discardPile = RiichiDiscardPile(),
        )
        val other = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(declarer, other),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.gameRepo.runAsSingleWrite(gameId) { fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai) }

        val otherView = fixtures.viewOf(gameId, other.id)
        val revealedIds = otherView.publicTileIds.intersect(otherView.players.flatMap { it.hand.standingTiles }.map { it.id }.toSet())
        assertEquals(declarer.hand.standingTiles.map { it.id }.toSet(), revealedIds)
        assertEquals(14, revealedIds.size)
        assertTrue(ninthYaochuuTile.id in revealedIds, "The drawn ninth terminal is part of the proof.")
    }

    /**
     * 驗證么九牌種類不足 9 種時，宣告不合法。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when fewer than nine yaochuu types`() = runTest {
        val fixtures = Fixtures()
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = handWithDrawnTile(nonYaochuuTile),
            discardPile = RiichiDiscardPile(),
        )
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(declarer), config = RiichiRuleConfig(), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.UnsupportedAction(gameId, playerId), result.error)
    }

    /**
     * 驗證玩家已經捨過牌時，不能再宣告九種九牌。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when not the first go-around`() = runTest {
        val fixtures = Fixtures()
        val alreadyDiscarded = RiichiDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.North))
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = handWithDrawnTile(ninthYaochuuTile),
            discardPile = alreadyDiscarded,
        )
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(declarer), config = RiichiRuleConfig(), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.UnsupportedAction(gameId, playerId), result.error)
    }

    /**
     * 驗證玩家尚未摸牌就嘗試宣告時，回傳 [GameError.UnsupportedAction]。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when player has not drawn yet`() = runTest {
        val fixtures = Fixtures()
        val declarer = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(declarer), config = RiichiRuleConfig(), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.UnsupportedAction(gameId, playerId), result.error)
    }

    /**
     * 驗證非當前回合玩家嘗試宣告時回傳 [GameError.NotPlayersTurn]。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when not players turn`() = runTest {
        val fixtures = Fixtures()
        val currentPlayer = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.SOUTH,
            hand = handWithDrawnTile(ninthYaochuuTile),
            discardPile = RiichiDiscardPile(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(currentPlayer, declarer),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.NotPlayersTurn(playerId, gameId), result.error)
    }

    /**
     * 驗證發起請求的玩家不在該對局中時回傳 [GameError.PlayerNotInGame]。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when player not in game`() = runTest {
        val fixtures = Fixtures()
        val declarer = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(declarer), config = RiichiRuleConfig())
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.PlayerNotInGame(playerId, gameId), result.error)
    }

    /**
     * 驗證對局不存在時回傳 [GameError.GameNotFound]。
     */
    @Test
    fun `test declare kyuushu kyuuhai fails when game not found`() = runTest {
        val fixtures = Fixtures()

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.GameNotFound(gameId), result.error)
    }

    /**
     * 建立輪到宣告者、摸到第 9 種么九牌的四人桌。
     *
     * @return 桌況。
     */
    private fun kyuushuTable(): TableState {
        val declarer = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = handWithDrawnTile(ninthYaochuuTile),
            discardPile = RiichiDiscardPile(),
        )
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it, discardPile = RiichiDiscardPile()) }
        return FakeRiichiTableStateFactory.create(id = gameId, players = listOf(declarer) + others, config = RiichiRuleConfig(), currentPlayerIndex = 0)
    }

    /** 宣告被採用時，流局呈現在交易鎖釋放之後、預備釋放之前排入一次。 */
    @Test
    fun `an accepted declaration queues its presentation once before releasing the reservation`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(kyuushuTable())
        val eventsAtQueueing = mutableListOf<List<String>>()
        val writingAtQueueing = mutableListOf<Boolean>()
        fixtures.presentationPublisher.onPublishExhaustiveDrawSettlement = {
            eventsAtQueueing += fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId)
            writingAtQueueing += fixtures.gameRepo.isWriting
        }

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertEquals(Outcome.Success(Unit), result)
        assertEquals(listOf(listOf(FakeGamePresentationPublisher.RESERVED)), eventsAtQueueing)
        assertEquals(listOf(false), writingAtQueueing)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
    }

    /** 宣告被拒時不排入呈現，預備仍釋放。 */
    @Test
    fun `a rejected declaration queues nothing and releases the reservation`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(kyuushuTable().let { it.copy(players = it.players.map { player -> if (player.id == playerId) player.copy(hand = handWithDrawnTile(nonYaochuuTile)) else player }) })

        val result = fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai)

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), result)
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
    }

    /** 取得預備失敗時不寫入。 */
    @Test
    fun `a failed reservation writes nothing`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(kyuushuTable())
        val before = fixtures.gameRepo.peekGame(gameId)
        val writesBefore = fixtures.gameRepo.writeCount
        val failure = IllegalStateException("reservation failed")
        fixtures.presentationPublisher.onReserveRoundConclusion = { throw failure }

        assertSame(failure, assertFails { fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai) })

        assertEquals(writesBefore, fixtures.gameRepo.writeCount)
        assertEquals(before, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
    }

    /** 取得預備與寫入之間讀檔：寫入被拒，對局不變、不排入呈現，預備釋放。 */
    @Test
    fun `a reload between the reservation and the write rejects the declaration`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setTableState(kyuushuTable())
        val before = fixtures.gameRepo.peekGame(gameId)
        fixtures.presentationPublisher.onReserveRoundConclusion = { fixtures.gameRepo.reload() }

        assertFailsWith<MatchReplacedException> { fixtures.useCase(gameId, playerId, RiichiExhaustiveDrawReason.KyuushuKyuuhai) }

        assertEquals(before, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
    }
}
