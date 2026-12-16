package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [JoinRoomUseCase] 的單元測試類別。
 *
 * 驗證玩家加入房間的各種情境，確保數據持久化與桌子歸屬正確。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JoinRoomUseCaseTest {

    /** 測試房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 測試房間房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 測試中加入房間的玩家識別碼。 */
    private val otherPlayerId: Uuid = Uuid.random()

    /** 測試房間使用的規則設定。 */
    private val config: MahjongRuleConfig = FakeMahjongRuleConfig()

    /**
     * 測試玩家成功加入房間，並歸屬這張桌子。
     */
    @Test
    fun `test join room successfully and claims the table`() = runTest {
        val roomRepo = FakeRoomRepository()
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = JoinRoomUseCase(roomRepo, memberships)

        val initialRoom = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(initialRoom)

        // Act
        val joinResult = useCase(roomId, otherPlayerId)
        assertTrue(joinResult is Outcome.Success, "Expected Success but got $joinResult")

        // Assert: 檢查權威資料
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertTrue(updatedRoom.playerIds.contains(otherPlayerId))
        assertEquals(roomId, memberships.getVenueId(otherPlayerId), "The new player should belong to the table.")
    }

    /**
     * 測試當房間已滿時，玩家加入應回傳 [RoomError.RoomIsFull]。
     */
    @Test
    fun `test join room fails when room is full`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = JoinRoomUseCase(roomRepo, PlayerMembershipRepositoryImpl())

        val fullPlayerIds = (1..4).map { Uuid.random() }
        val fullRoom = Room(id = roomId, hostId = fullPlayerIds.first(), gameConfig = GameConfig(config), playerIds = fullPlayerIds)
        roomRepo.setRoom(fullRoom)

        val result = useCase(roomId, otherPlayerId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /**
     * 測試當玩家已在房間內時，重複加入應回傳 [RoomError.PlayerAlreadyInRoom]。
     */
    @Test
    fun `test join room fails when player already in room`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = JoinRoomUseCase(roomRepo, PlayerMembershipRepositoryImpl())

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /** 同一玩家的另一個加入請求已讓他入座時，這次加入失敗不釋放他的歸屬。 */
    @Test
    fun `a failed duplicate join keeps the membership of the join that succeeded`() = runTest {
        val roomRepo = FakeRoomRepository()
        roomRepo.setRoom(Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, otherPlayerId)))
        val memberships = PlayerMembershipRepositoryImpl()
        memberships.claim(otherPlayerId, roomId)
        val useCase = JoinRoomUseCase(roomRepo, memberships)

        val result = useCase(roomId, otherPlayerId)

        assertEquals(Outcome.Error(RoomError.PlayerAlreadyInRoom(otherPlayerId, roomId)), result)
        assertEquals(roomId, memberships.getVenueId(otherPlayerId))
    }

    /** 同一玩家的兩個加入請求同時進行時，先失敗的那個不釋放歸屬，之後在空出的座位加入成功的那個保有歸屬。 */
    @Test
    fun `a failed join leaves the membership to a pending join of the same player`() = runTest {
        val roomRepo = GatedRoomRepository(FakeRoomRepository())
        val seatedIds = listOf(hostId) + List(3) { Uuid.random() }
        roomRepo.setRoom(Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = seatedIds))
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = JoinRoomUseCase(roomRepo, memberships)

        val first = async { useCase(roomId, otherPlayerId) }
        val second = async { useCase(roomId, otherPlayerId) }
        runCurrent()
        roomRepo.gates[0].complete(Unit)
        assertEquals(Outcome.Error(RoomError.RoomIsFull(roomId)), first.await())
        assertEquals(roomId, memberships.getVenueId(otherPlayerId))
        roomRepo.setRoom(checkNotNull(roomRepo.getRoom(roomId)).let { it.copy(playerIds = it.playerIds - seatedIds.last()) })
        roomRepo.gates[1].complete(Unit)

        assertEquals(Outcome.Success(Unit), second.await())
        assertEquals(roomId, memberships.getVenueId(otherPlayerId))
    }

    /** 加入失敗且玩家不在房間時退回這次占用的歸屬。 */
    @Test
    fun `a failed join releases its claim`() = runTest {
        val roomRepo = FakeRoomRepository()
        val memberships = PlayerMembershipRepositoryImpl()

        val result = JoinRoomUseCase(roomRepo, memberships)(roomId, otherPlayerId)

        assertEquals(Outcome.Error(RoomError.RoomNotFound(roomId)), result)
        assertNull(memberships.getVenueId(otherPlayerId))
    }

    /**
     * 依呼叫順序讓每次更新先等待對應的閘門，模擬並發請求的更新時機。
     *
     * @property delegate 實際保存房間的倉庫。
     */
    private class GatedRoomRepository(private val delegate: RoomRepository) : RoomRepository by delegate {
        /** 依呼叫順序對應的閘門，完成後該次更新才執行。 */
        val gates = List(2) { CompletableDeferred<Unit>() }

        /** 已開始的更新次數。 */
        private var updates = 0

        override suspend fun <T> update(id: Uuid, held: VenueWriteProof?, block: suspend (Room?) -> Pair<Room?, T>): T {
            gates[updates++].await()
            return delegate.update(id, held, block)
        }
    }
}
