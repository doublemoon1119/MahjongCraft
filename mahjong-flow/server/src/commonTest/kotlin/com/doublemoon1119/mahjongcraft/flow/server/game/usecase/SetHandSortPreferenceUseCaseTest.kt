package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [SetHandSortPreferenceUseCase] 的單元測試類別。
 *
 * 驗證偏好本身正確記錄、只在玩家目前坐在對局中且沒有還沒決定的摸牌（`Hand.lastDrawn == null`）時
 * 才立即整理手牌並重新呈現。
 */
class SetHandSortPreferenceUseCaseTest {

    /** 測試對局的識別碼。 */
    private val gameId = Uuid.random()

    /** 測試玩家的識別碼。 */
    private val playerId = Uuid.random()

    /** 整理手牌用例的測試相依項。 */
    private class Fixtures {
        /** 測試用對局資料倉庫。 */
        val gameRepo = FakeGameRepository()

        /** 已註冊內建規則的模組註冊中心。 */
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }

        /** 保存玩家手牌排序偏好的測試儲存。 */
        val preferenceStore = HandSortPreferenceStore()

        /** 記錄手牌呈現要求的替身。 */
        val presentationPublisher = FakeGamePresentationPublisher()

        /** 受測手牌排序偏好用例。 */
        val useCase = SetHandSortPreferenceUseCase(gameRepo, moduleRegistry, preferenceStore, presentationPublisher)
    }

    /** 用來確認整理不會移動最後摸牌的牌張。 */
    private val sortedLastTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1))

    /** 順序刻意打亂的測試手牌。 */
    private val unsortedTiles = listOf(
        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5)),
        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 3)),
    )

    /** 重連恢復偏好時只更新暫存值，不得整理手牌或覆蓋尚未完成的開局發牌呈現。 */
    @Test
    fun `test restoring preference does not organize or present the hand`() = runTest {
        val fixtures = Fixtures()
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = unsortedTiles),
        )
        val table = FakeTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.RESTORE)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
        assertEquals(unsortedTiles, fixtures.gameRepo.getTableState(gameId)?.players?.single()?.hand?.tiles)
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty())
    }

    /** 停用時只更新偏好本身，不觸碰手牌，也不重新呈現。 */
    @Test
    fun `test disabling only records the preference`() = runTest {
        val fixtures = Fixtures()
        fixtures.preferenceStore.set(playerId, true)

        fixtures.useCase(playerId, false, HandSortPreferenceUpdateMode.USER_CHANGE)

        assertFalse(fixtures.preferenceStore.isEnabled(playerId))
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty())
    }

    /** 啟用且玩家目前沒有還沒決定的摸牌時，立即整理手牌並重新呈現這個座位。 */
    @Test
    fun `test enabling organizes hand immediately when there is no pending draw`() = runTest {
        val fixtures = Fixtures()
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = unsortedTiles),
        )
        val table = FakeTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
        val newState = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(newState)
        val organizedTiles = newState.players.first { it.id == playerId }.hand.tiles
        val expectedTiles = listOf(unsortedTiles[1], unsortedTiles[0], unsortedTiles[2])
        assertEquals(expectedTiles, organizedTiles)
        assertEquals(expectedTiles, fixtures.presentationPublisher.getLastPresentedTableState(gameId)?.players?.single()?.hand?.tiles)
        assertEquals(
            expected = listOf(TableStepEvent.HandsSorted(setOf(playerId))),
            actual = fixtures.presentationPublisher.getPublishedTableSteps(gameId).single().events,
        )
    }

    /** 啟用時手牌已經整齊，整理沒有改變牌桌，仍重新呈現這個座位。 */
    @Test
    fun `test enabling presents a hand that is already organized`() = runTest {
        val fixtures = Fixtures()
        val organizedTiles = listOf(unsortedTiles[1], unsortedTiles[0], unsortedTiles[2])
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = organizedTiles),
        )
        val table = FakeTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
        assertEquals(organizedTiles, fixtures.gameRepo.getTableState(gameId)?.players?.single()?.hand?.tiles)
        assertEquals(1, fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).size)
        assertEquals(organizedTiles, fixtures.presentationPublisher.getLastPresentedTableState(gameId)?.players?.single()?.hand?.tiles)
        assertEquals(
            expected = listOf(TableStepEvent.HandsSorted(setOf(playerId))),
            actual = fixtures.presentationPublisher.getPublishedTableSteps(gameId).single().events,
        )
    }

    /** 關閉自動整理不會將已有手牌改成另一種順序。 */
    @Test
    fun `test disabling keeps the current hand order unchanged`() = runTest {
        val fixtures = Fixtures()
        fixtures.preferenceStore.set(playerId, true)
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = unsortedTiles),
        )
        fixtures.gameRepo.setTableState(
            state = FakeTableStateFactory.create(
                id = gameId,
                players = listOf(player),
                config = RiichiRuleConfig(),
            ),
        )
        fixtures.useCase(playerId, false, HandSortPreferenceUpdateMode.USER_CHANGE)
        assertFalse(fixtures.preferenceStore.isEnabled(playerId))
        assertEquals(unsortedTiles, fixtures.gameRepo.getTableState(gameId)?.players?.single()?.hand?.tiles)
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty())
    }

    /** 啟用但玩家手上還有一張尚未決定的摸牌時，這次先不整理，不打斷還沒做的決定。 */
    @Test
    fun `test enabling does not organize when a draw is still pending`() = runTest {
        val fixtures = Fixtures()
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = unsortedTiles, lastDrawn = sortedLastTile),
        )
        val table = FakeTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
        val newState = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(newState)
        val unchangedPlayer = newState.players.first { it.id == playerId }
        assertEquals(unsortedTiles, unchangedPlayer.hand.tiles)
        assertEquals(sortedLastTile, unchangedPlayer.hand.lastDrawn)
        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).isEmpty())
    }

    /**
     * 兩位玩家在場地被其他寫入持有時先後啟用自動理牌：兩筆理牌依登記順序各自採用，每筆的呈現在下一筆採用之前、
     * 以自己採用的桌況排入；最後一筆的呈現在它仍持有場地時排入；最後的權威手牌與最後呈現的手牌一致。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `two queued sorts adopt and present one at a time in their order`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store)
        val publisher = FakeGamePresentationPublisher()
        val preferences = HandSortPreferenceStore()
        val useCase = SetHandSortPreferenceUseCase(repository, MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }, preferences, publisher)
        val secondPlayerId = Uuid.random()
        val players = listOf(
            FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = unsortedTiles)),
            FakeMahjongPlayerFactory.create(id = secondPlayerId, initialSeat = Wind.SOUTH, hand = Hand(tiles = unsortedTiles.map { FakeIdentifiedTileFactory.create(it.tile) })),
        )
        val game = Game(
            tableState = FakeTableStateFactory.create(id = gameId, players = players, config = RiichiRuleConfig(), tileWall = TileWall(emptyList())),
            flowConfig = GameFlowConfig(),
        )
        repository.updateGame(gameId) { game to Unit }
        val sortedOrder = listOf(1, 0, 2)
        val handsAtPublish = mutableListOf<Map<Uuid, List<Uuid>>>()
        val heldVenuesAtPublish = mutableListOf<Int>()
        publisher.onPresented = { _, venueId ->
            heldVenuesAtPublish += store.venueWrites.registeredVenueCount
            val authoritative = store.published.value.snapshot.games.getValue(venueId).tableState
            handsAtPublish += authoritative.players.associate { player -> player.id to player.hand.tiles.map { it.id } }
        }
        val holderRelease = CompletableDeferred<Unit>()
        val holder = launch { store.venueWrites.write(gameId) { holderRelease.await() } }
        runCurrent()

        val first = launch { useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        runCurrent()
        val second = launch { useCase(secondPlayerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        runCurrent()

        assertTrue(publisher.getPublishedTableSteps(gameId).isEmpty(), "both sorts wait behind the holder")
        holderRelease.complete(Unit)
        joinAll(holder, first, second)

        val sortedIds = { id: Uuid -> players.first { it.id == id }.hand.tiles.let { tiles -> sortedOrder.map { tiles[it].id } } }
        val unsortedIds = { id: Uuid -> players.first { it.id == id }.hand.tiles.map { it.id } }
        assertEquals(
            expected = listOf(
                mapOf(playerId to sortedIds(playerId), secondPlayerId to unsortedIds(secondPlayerId)),
                mapOf(playerId to sortedIds(playerId), secondPlayerId to sortedIds(secondPlayerId)),
            ),
            actual = handsAtPublish,
            message = "each sort is presented before the next one is adopted",
        )
        val steps = publisher.getPublishedTableSteps(gameId)
        assertEquals(
            expected = listOf(setOf(playerId), setOf(secondPlayerId)),
            actual = steps.map { step -> step.events.filterIsInstance<TableStepEvent.HandsSorted>().single().playerIds },
        )
        assertEquals(handsAtPublish, steps.map { step -> step.tableState.players.associate { player -> player.id to player.hand.tiles.map { it.id } } })
        assertEquals(
            expected = handsAtPublish.last(),
            actual = store.published.value.snapshot.games.getValue(gameId).tableState.players.associate { player -> player.id to player.hand.tiles.map { it.id } },
        )
        assertEquals(1, heldVenuesAtPublish.last(), "the last sort is presented while it still holds the venue")
        assertEquals(0, store.venueWrites.registeredVenueCount)
    }
}
