package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 以正式的權威狀態驗證 [GameExpectation] 的兩種條件與 [VersionedGameReader.withExpectedDecision] 的零寫入出口。 */
class GameExpectationTest {
    /** 只改不屬於決策依據的內容（立牌排列、保留時間）時，讀取點仍符合決策條件，但不再符合值條件。 */
    @Test
    fun `changes outside the decision basis keep the decision`() = runTest {
        val (store, reading) = seeded()
        store.change { game ->
            val player = game.tableState.players.first()
            val reordered = player.copy(hand = player.hand.copy(tiles = player.hand.tiles.reversed()))
            game.copy(tableState = game.tableState.copy(players = listOf(reordered) + game.tableState.players.drop(1)))
        }
        store.change { game -> game.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { (_, reserve) -> reserve + 1.seconds }) }

        val current = store.getGameVersioned(reading.game.id)
        assertTrue(GameExpectation.SameDecision(reading).matches(current))
        assertFalse(GameExpectation.SameGame(reading.game).matches(current))
    }

    /** 決策依據改變後又改回同樣內容：依據回到原樣，但決策修訂已前進，決策條件不符。 */
    @Test
    fun `a decision changed and changed back no longer matches`() = runTest {
        val (store, reading) = seeded()
        store.change { it.copy(isMatchOver = true) }
        store.change { it.copy(isMatchOver = false) }

        val current = store.getGameVersioned(reading.game.id)
        assertEquals(reading.game.copy(decisionRevision = 2L), current.game)
        assertFalse(GameExpectation.SameDecision(reading).matches(current))
    }

    /** 以同樣內容重新載入，或另一個權威狀態來源的相同對局，都不符合決策條件。 */
    @Test
    fun `a reload or another store never matches`() = runTest {
        val (store, reading) = seeded()
        val other = AuthoritativeStateStore().apply { load(store.snapshot()) }
        assertFalse(GameExpectation.SameDecision(reading).matches(other.getGameVersioned(reading.game.id)))

        store.load(store.snapshot())
        val reloaded = store.getGameVersioned(reading.game.id)
        assertEquals(reading.game, reloaded.game)
        assertFalse(GameExpectation.SameDecision(reading).matches(reloaded))
        assertTrue(GameExpectation.SameGame(reading.game).matches(reloaded))
    }

    /** 對局移除或換成下一場時不符合決策條件。 */
    @Test
    fun `a removed or replaced match never matches`() = runTest {
        val (store, reading) = seeded()
        val next = game().let { it.copy(tableState = it.tableState.copy(id = reading.game.id)) }
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (next.id to next)), Unit) }
        assertFalse(GameExpectation.SameDecision(reading).matches(store.getGameVersioned(reading.game.id)))

        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - next.id), Unit) }
        assertFalse(GameExpectation.SameDecision(reading).matches(store.getGameVersioned(reading.game.id)))
    }

    /** 沒有寫入就返回時，以版本讀取確認決策條件：決策已改變為過期，只改其他內容仍套用。 */
    @Test
    fun `a decision scope that writes nothing checks the decision on return`() = runTest {
        val (store, reading) = seeded()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

        store.change { it.copy(remainingReserveByPlayerId = it.remainingReserveByPlayerId.mapValues { (_, reserve) -> reserve + 1.seconds }) }
        assertEquals(ExpectedGameResult.Applied(Unit), repository.withExpectedDecision(reading) {})

        store.change { it.copy(isMatchOver = true) }
        assertIs<ExpectedGameResult.Stale>(repository.withExpectedDecision(reading) {})
    }

    /**
     * 建立一場對局，回傳權威狀態與讀取點。
     *
     * @return 權威狀態與讀取點。
     */
    private suspend fun seeded(): Pair<AuthoritativeStateStore, GameReading> {
        val store = AuthoritativeStateStore()
        val game = game()
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        return store to assertNotNull(componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).readGame(game.id))
    }

    /**
     * 以一般提交改變唯一的一場對局。
     *
     * @param change 改變方式。
     */
    private suspend fun AuthoritativeStateStore.change(change: (Game) -> Game) {
        update { state -> AuthoritativeStateUpdate(state.copy(games = state.games.mapValues { (_, game) -> change(game) }), Unit) }
    }

    /**
     * 兩名玩家的測試對局。
     *
     * @return 對局。
     */
    private fun game(): Game {
        val players = listOf(Wind.EAST, Wind.SOUTH).map { wind ->
            FakeMahjongPlayerFactory.create(
                initialSeat = wind,
                hand = Hand(tiles = listOf(Tile.Honor.Red, Tile.Honor.East, Tile.Honor.North).map { IdentifiedTile(Uuid.random(), it) }),
            )
        }
        return Game(tableState = FakeTableStateFactory.create(players = players), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
    }
}
