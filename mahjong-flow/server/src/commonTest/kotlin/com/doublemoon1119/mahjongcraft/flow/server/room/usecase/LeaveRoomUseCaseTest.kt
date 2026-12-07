package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [LeaveRoomUseCase] 的單元測試類別。
 */
class LeaveRoomUseCaseTest {

    /** 測試房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 測試房間房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 測試房間使用的規則設定。 */
    private val config: MahjongRuleConfig = FakeMahjongRuleConfig()

    /**
     * 測試普通玩家離開房間：房間移除這位玩家，並釋放他的桌子歸屬，房主仍歸屬這張桌子。
     */
    @Test
    fun `test guest player leaves and releases the table`() = runTest {
        val roomRepo = FakeRoomRepository()
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = LeaveRoomUseCase(roomRepo, memberships)

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)
        assertTrue(memberships.claim(hostId, roomId))
        assertTrue(memberships.claim(guestId, roomId))

        val result = useCase(roomId, guestId)
        assertTrue(result is Outcome.Success, "Expected Success but got $result")

        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertFalse(updatedRoom.playerIds.contains(guestId), "The room should no longer contain the guest.")
        assertNull(memberships.getVenueId(guestId), "The leaving guest should no longer belong to the table.")
        assertEquals(roomId, memberships.getVenueId(hostId), "The host should still belong to the table.")
    }

    /**
     * 測試房主離開時，房間解散，所有成員的桌子歸屬都被釋放。
     */
    @Test
    fun `test host leaving dissolves the room and releases every member`() = runTest {
        val roomRepo = FakeRoomRepository()
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = LeaveRoomUseCase(roomRepo, memberships)

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)
        assertTrue(memberships.claim(hostId, roomId))
        assertTrue(memberships.claim(guestId, roomId))

        val dissolveResult = useCase(roomId, hostId)
        assertTrue(dissolveResult is Outcome.Success, "Expected Success but got $dissolveResult")

        assertNull(roomRepo.getRoom(roomId), "The room should be dissolved.")
        assertNull(memberships.getVenueId(hostId), "The host should no longer belong to the table.")
        assertNull(memberships.getVenueId(guestId), "The guest should no longer belong to the table.")
    }

    /**
     * 測試對不存在的房間執行離開操作時，應回傳 [RoomError.RoomNotFound]。
     */
    @Test
    fun `test leave room fails when room does not exist`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = LeaveRoomUseCase(roomRepo, PlayerMembershipRepositoryImpl())

        val result = useCase(roomId, hostId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
        assertEquals(RoomError.RoomNotFound(roomId), result.error)
    }

    /** 玩家成功離開後應釋放場地歸屬。 */
    @Test
    fun `test leaving room releases player membership`() = runTest {
        val roomRepo = FakeRoomRepository()
        val memberships = PlayerMembershipRepositoryImpl()
        val guestId = Uuid.random()
        roomRepo.setRoom(Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId)))
        memberships.claim(guestId, roomId)
        val useCase = LeaveRoomUseCase(
            roomRepository = roomRepo,
            membershipRepository = memberships,
        )

        val result = useCase(roomId, guestId)

        assertTrue(result is Outcome.Success)
        assertNull(memberships.getVenueId(guestId))
    }
}
