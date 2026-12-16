package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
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
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

        /** 保存玩家手牌排序偏好的測試儲存。 */
        val preferenceStore = HandSortPreferenceStore()

        /** 記錄手牌呈現要求的替身。 */
        val presentationPublisher = FakeGamePresentationPublisher()

        /** 取得場地寫入用的權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 玩家所屬的場地。 */
        val memberships = PlayerMembershipRepositoryImpl()

        /** 受測手牌排序偏好用例。 */
        val useCase = SetHandSortPreferenceUseCase(gameRepo, moduleRegistry, preferenceStore, presentationPublisher, store, memberships)

        /**
         * 設定牌桌並讓其中的玩家屬於這個場地。
         *
         * @param state 牌桌。
         */
        suspend fun seat(state: TableState) {
            gameRepo.setTableState(state)
            state.players.forEach { player -> memberships.claim(player.id, state.id) }
        }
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
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.seat(table)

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
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.seat(table)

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
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.seat(table)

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
        fixtures.seat(
            state = FakeRiichiTableStateFactory.create(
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
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
        )
        fixtures.seat(table)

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
     * 同桌較早的寫入持有場地、還沒讀偏好時，排在後面的偏好更新（三種方式）都不影響它；放行後依序生效。
     */
    @Test
    fun `a preference change waits behind an earlier write of the same table`() = runTest {
        HandSortPreferenceUpdateMode.entries.forEach { mode ->
            listOf(true, false).forEach { enabled ->
                val fixtures = Fixtures()
                fixtures.preferenceStore.set(playerId, !enabled)
                fixtures.seat(
                    state = FakeRiichiTableStateFactory.create(
                        id = gameId,
                        players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = unsortedTiles))),
                        config = RiichiRuleConfig(),
                        tileWall = TileWall(emptyList()),
                    ),
                )
                val readBeforeRelease = CompletableDeferred<Unit>()
                var observed: Boolean? = null
                val earlier = launch {
                    fixtures.store.writeVenue(gameId) {
                        readBeforeRelease.await()
                        observed = fixtures.preferenceStore.isEnabled(playerId)
                    }
                }
                testScheduler.runCurrent()
                val change = launch { fixtures.useCase(playerId, enabled, mode) }
                testScheduler.runCurrent()

                assertEquals(!enabled, fixtures.preferenceStore.isEnabled(playerId), "mode=$mode enabled=$enabled waits for the earlier write")
                readBeforeRelease.complete(Unit)
                joinAll(earlier, change)

                assertEquals(!enabled, observed, "mode=$mode enabled=$enabled: the earlier write reads the old value")
                assertEquals(enabled, fixtures.preferenceStore.isEnabled(playerId))
            }
        }
    }

    /** 玩家已離開舊場地、加入另一個場地時，改在新的場地更新並整理，舊場地不收到理牌步驟。 */
    @Test
    fun `a player who moved is sorted at the new venue only`() = runTest {
        val fixtures = Fixtures()
        val oldVenue = Uuid.random()
        fixtures.memberships.claim(playerId, oldVenue)
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = unsortedTiles))),
                config = RiichiRuleConfig(),
                tileWall = TileWall(emptyList()),
            ),
        )
        val moveRelease = CompletableDeferred<Unit>()
        val move = launch {
            fixtures.store.writeVenue(oldVenue) {
                moveRelease.await()
                fixtures.memberships.release(playerId, oldVenue)
                fixtures.memberships.claim(playerId, gameId)
            }
        }
        testScheduler.runCurrent()
        val change = launch { fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        testScheduler.runCurrent()
        moveRelease.complete(Unit)
        joinAll(move, change)

        assertTrue(fixtures.presentationPublisher.getPublishedTableStepBatches(oldVenue).isEmpty())
        assertEquals(listOf(unsortedTiles[1], unsortedTiles[0], unsortedTiles[2]), fixtures.gameRepo.getTableState(gameId)?.players?.single()?.hand?.tiles)
        assertEquals(1, fixtures.presentationPublisher.getPublishedTableStepBatches(gameId).size)
    }

    /** 排在舊場地等待時玩家移到新場地：新場地上較早排入的寫入仍看到原本的偏好，偏好在新場地輪到時才生效。 */
    @Test
    fun `a moved player's change waits for the new venue's earlier writes`() = runTest {
        val fixtures = Fixtures()
        val oldVenue = Uuid.random()
        fixtures.memberships.claim(playerId, oldVenue)
        fixtures.seat(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = unsortedTiles))),
                config = RiichiRuleConfig(),
                tileWall = TileWall(emptyList()),
            ),
        )
        fixtures.memberships.release(playerId, gameId)
        fixtures.memberships.claim(playerId, oldVenue)
        val oldRelease = CompletableDeferred<Unit>()
        val newRelease = CompletableDeferred<Unit>()
        var observedByEarlierWrite: Boolean? = null
        val oldHolder = launch { fixtures.store.writeVenue(oldVenue) { oldRelease.await() } }
        testScheduler.runCurrent()
        val change = launch { fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        testScheduler.runCurrent()
        fixtures.memberships.release(playerId, oldVenue)
        fixtures.memberships.claim(playerId, gameId)
        val newHolder = launch {
            fixtures.store.writeVenue(gameId) {
                newRelease.await()
                observedByEarlierWrite = fixtures.preferenceStore.isEnabled(playerId)
            }
        }
        testScheduler.runCurrent()
        oldRelease.complete(Unit)
        testScheduler.runCurrent()

        assertFalse(fixtures.preferenceStore.isEnabled(playerId), "the old venue does not apply the change")
        newRelease.complete(Unit)
        joinAll(oldHolder, newHolder, change)
        assertEquals(false, observedByEarlierWrite)
        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
    }

    /** 等待期間離開所有場地時仍記錄偏好。 */
    @Test
    fun `a player who left every venue while waiting still records the preference`() = runTest {
        val fixtures = Fixtures()
        val oldVenue = Uuid.random()
        fixtures.memberships.claim(playerId, oldVenue)
        val oldRelease = CompletableDeferred<Unit>()
        val oldHolder = launch {
            fixtures.store.writeVenue(oldVenue) {
                oldRelease.await()
                fixtures.memberships.release(playerId, oldVenue)
            }
        }
        testScheduler.runCurrent()
        val change = launch { fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        testScheduler.runCurrent()
        oldRelease.complete(Unit)
        joinAll(oldHolder, change)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
    }

    /** 不屬於任何場地時更新偏好，不取得任何場地的寫入。 */
    @Test
    fun `a player without a venue only records the preference`() = runTest {
        val fixtures = Fixtures()

        fixtures.useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE)

        assertTrue(fixtures.preferenceStore.isEnabled(playerId))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /**
     * 兩位玩家在場地被其他寫入持有時先後啟用自動理牌：兩筆理牌依登記順序各自採用，每筆的呈現在下一筆採用之前、
     * 以自己採用的桌況排入；最後一筆的呈現在它仍持有場地時排入；最後的權威手牌與最後呈現的手牌一致。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `two queued sorts adopt and present one at a time in their order`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val publisher = FakeGamePresentationPublisher()
        val preferences = HandSortPreferenceStore()
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = SetHandSortPreferenceUseCase(
            gameRepository = repository,
            moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
            preferenceStore = preferences,
            presentationPublisher = publisher,
            store = store,
            memberships = memberships,
        )
        val secondPlayerId = Uuid.random()
        val players = listOf(
            FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = unsortedTiles)),
            FakeMahjongPlayerFactory.create(id = secondPlayerId, initialSeat = Wind.SOUTH, hand = Hand(tiles = unsortedTiles.map { FakeIdentifiedTileFactory.create(it.tile) })),
        )
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(id = gameId, players = players, config = RiichiRuleConfig(), tileWall = TileWall(emptyList())),
            flowConfig = GameFlowConfig(),
        )
        repository.updateGame(gameId) { game to Unit }
        players.forEach { player -> memberships.claim(player.id, gameId) }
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
        testScheduler.runCurrent()

        val first = launch { useCase(playerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        testScheduler.runCurrent()
        val second = launch { useCase(secondPlayerId, true, HandSortPreferenceUpdateMode.USER_CHANGE) }
        testScheduler.runCurrent()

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
