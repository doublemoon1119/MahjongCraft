package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [ToggleReadyUseCase] 的單元測試類別。
 */
class ToggleReadyUseCaseTest {

    /** 受測房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 測試房間使用的規則設定。 */
    private val config: MahjongRuleConfig = FakeMahjongRuleConfig()

    /**
     * 測試普通玩家切換準備狀態後，房間資料記錄這位玩家已準備。
     */
    @Test
    fun `test toggle ready records the guest as ready`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ToggleReadyUseCase(roomRepo)

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)

        // Act: 客場玩家切換準備
        val toggleResult = useCase(roomId, guestId)
        assertTrue(toggleResult is Outcome.Success, "Expected Success but got $toggleResult")

        // Assert: 檢查持久化資料
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertTrue(updatedRoom.readyPlayerIds.contains(guestId), "Guest player should be in ready set.")
    }

    /**
     * 測試當房主嘗試切換準備狀態時，不應發生任何改變。
     */
    @Test
    fun `test toggle ready does nothing for host`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ToggleReadyUseCase(roomRepo)

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        // Act
        val toggleResult = useCase(roomId, hostId)
        assertTrue(toggleResult is Outcome.Success, "Expected Success but got $toggleResult")

        // Assert
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertFalse(updatedRoom.readyPlayerIds.contains(hostId), "Host should never be in ready set.")
    }

    /**
     * 驗證不在房間內的玩家操作會回傳錯誤結果。
     */
    @Test
    fun `test toggle ready fails when player not in room`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ToggleReadyUseCase(roomRepo)

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val strangerId = Uuid.random()

        // Act & Assert
        val result = useCase(roomId, strangerId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }
}
