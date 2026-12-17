package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 要求寫入證明的 [AuthoritativeStateStore]：證明的檢查，以及倉庫的每個場地寫入入口都帶著證明。 */
class VenueWriteProofEnforcementTest {
    /** 要求證明的權威狀態。 */
    private val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)

    /** 改變對局卻沒有證明、證明屬於其他場地或其他執行階段時不寫入。 */
    @Test
    fun `a venue change needs a proof of this runtime covering the venue`() = runTest {
        val game = game()
        val other = AuthoritativeStateStore().venueWrites

        assertFailsWith<IllegalStateException> { putGame(game, proof = null) }
        assertFailsWith<IllegalStateException> { store.venueWrites.write(Uuid.random()) { proof -> putGame(game, proof) } }
        assertFailsWith<IllegalStateException> { other.write(game.id) { proof -> putGame(game, proof) } }
        assertNull(store.getGame(game.id))

        store.venueWrites.write(game.id) { proof -> putGame(game, proof) }

        assertEquals(game.id, store.getGame(game.id)?.id)
    }

    /** 一個場地的證明不能同時授權另一個場地的改變。 */
    @Test
    fun `a proof for one venue cannot authorize a second venue`() = runTest {
        val game = game()
        val room = room()

        assertFailsWith<IllegalStateException> {
            store.venueWrites.write(game.id) { proof ->
                store.update { state ->
                    AuthoritativeStateUpdate(
                        state = state.copy(games = state.games + (game.id to game), rooms = state.rooms + (room.id to room)),
                        result = Unit,
                        writeProof = proof,
                    )
                }
            }
        }

        assertNull(store.getGame(game.id))
        assertNull(store.getRoom(room.id))
    }

    /** 沒有改變對局或房間的交易不需要證明；移除場地同樣要證明。 */
    @Test
    fun `non-venue writes need no proof but removals do`() = runTest {
        store.update { state -> AuthoritativeStateUpdate(state, Unit) }
        val game = game()
        store.venueWrites.write(game.id) { proof -> putGame(game, proof) }

        assertFailsWith<IllegalStateException> { store.update { state -> AuthoritativeStateUpdate(state.copy(games = emptyMap()), Unit) } }

        assertEquals(game.id, store.getGame(game.id)?.id)
    }

    /** 要求證明時，整份載入只能在初始化期間，或關閉並排空之後；開放中與中止後都拒絕。 */
    @Test
    fun `loading needs initialization or a drained close`() = runTest {
        val initializing = AuthoritativeStateStore(enforcesVenueWriteProofs = true, startsInitializing = true)
        val game = game()
        val loaded = AuthoritativeStateSnapshot(games = mapOf(game.id to game))

        initializing.load(loaded)
        initializing.openVenueWrites()
        assertFailsWith<IllegalStateException> { initializing.load(AuthoritativeStateSnapshot()) }
        initializing.closeVenueWrites()
        assertEquals(true, initializing.awaitVenueWritesDrained(1.seconds))
        initializing.load(AuthoritativeStateSnapshot())
        assertNull(initializing.getGame(game.id))

        val aborted = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        aborted.abortVenueWrites()
        assertFailsWith<IllegalStateException> { aborted.load(AuthoritativeStateSnapshot()) }
    }

    /** 倉庫的對局、桌況與房間寫入都自己取得場地並帶上證明。 */
    @Test
    fun `repository writes carry their proof`() = runTest {
        val games = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val rooms = RoomRepositoryImpl(store)
        val table = FakeTableStateFactory.create()
        val room = room()

        val joined = Uuid.random()

        games.setTableState(table)
        assertEquals(table, games.getTableState(table.id))
        games.updateGame(table.id) { current -> current?.copy(automaticControlRevision = 1) to Unit }
        assertEquals(1, store.getGame(table.id)?.automaticControlRevision)
        games.update(table.id) { state -> state?.copy(roundSerial = state.roundSerial + 1) to Unit }
        assertEquals(table.roundSerial + 1, games.getTableState(table.id)?.roundSerial)
        val replaced = table.copy(roundSerial = table.roundSerial + 5)
        games.setTableState(replaced)
        assertEquals(replaced, games.getTableState(table.id))
        assertEquals(1, store.getGame(table.id)?.automaticControlRevision)
        games.removeTableState(table.id)
        assertNull(store.getGame(table.id))
        rooms.setRoom(room)
        assertEquals(room, store.getRoom(room.id))
        rooms.update(room.id) { current -> current?.copy(playerIds = current.playerIds + joined) to Unit }
        assertEquals(room.playerIds + joined, store.getRoom(room.id)?.playerIds)
        rooms.removeRoom(room.id)
        assertNull(store.getRoom(room.id))
    }

    /** 持有場地寫入時，倉庫只能經已持有入口寫入同一個場地；不交證明會再取得同一個場地而失敗。 */
    @Test
    fun `a holder writes through the repository with its proof`() = runTest {
        val games = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val rooms = RoomRepositoryImpl(store)
        val table = FakeTableStateFactory.create()
        val room = room()

        store.venueWrites.write(table.id) { proof ->
            assertFailsWith<IllegalStateException> { games.setTableState(table) }
            games.setTableState(table, held = proof)
            games.updateGame(table.id, held = proof) { current -> current?.copy(automaticControlRevision = 1) to Unit }
        }
        store.venueWrites.write(room.id) { proof ->
            assertFailsWith<IllegalStateException> { rooms.setRoom(room) }
            rooms.setRoom(room, held = proof)
            rooms.update(room.id, held = proof) { current -> current to Unit }
        }

        assertEquals(1, store.getGame(table.id)?.automaticControlRevision)
        assertEquals(room, store.getRoom(room.id))
    }

    /**
     * 直接寫入一場對局。
     *
     * @param game 要寫入的對局。
     * @param proof 交易帶的證明。
     */
    private suspend fun putGame(game: Game, proof: VenueWriteProof?) {
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit, writeProof = proof) }
    }

    /** 建立測試對局。 */
    private fun game(): Game = Game(FakeTableStateFactory.create(), GameFlowConfig(), matchSeed = testMatchSeed(0))

    /** 建立測試房間。 */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
    }
}
