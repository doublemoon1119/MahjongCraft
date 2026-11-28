package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [AddAiPlayerUseCase] 的單元測試類別。
 */
class AddAiPlayerUseCaseTest {

    /** 測試房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 測試房間房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 允許新增最多四名玩家的測試規則設定。 */
    private val config = FakeMahjongRuleConfig(maxPlayers = 4)

    /**
     * 驗證房主新增 AI 後，AI ID 應同時出現在 playerIds 與 aiPlayerIds 中，且為已準備狀態。
     */
    @Test
    fun `test host adds ai successfully`() = runTest {
        val roomRepo = FakeRoomRepository()
        val snapshotRepo = FakeRoomSnapshotRepository()
        val service = FakeRoomEventPublisher()
        val useCase = AddAiPlayerUseCase(roomRepo, snapshotRepo, service, strategyRegistry())

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        // Act
        val result = useCase(roomId, hostId)
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val aiId = result.value.aiId

        // Assert
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertTrue(updatedRoom.playerIds.contains(aiId), "AI should be in player list.")
        assertTrue(updatedRoom.aiPlayerIds.contains(aiId), "AI should be marked as AI.")
        assertTrue(updatedRoom.readyPlayerIds.contains(aiId), "AI should be ready by default.")

        // 驗證通知
        assertEquals(
            expected = JoinReason.Joined,
            actual = service.getJoinReason(roomId, hostId, aiId),
        )
    }

    /**
     * 驗證不傳 strategyKey 時，預設存入初級 [BuiltInAiStrategyKeys.BEGINNER]。
     */
    @Test
    fun `test add ai without strategyKey defaults to the beginner strategy`() = runTest {
        val roomRepo = FakeRoomRepository()
        val snapshotRepo = FakeRoomSnapshotRepository()
        val service = FakeRoomEventPublisher()
        val useCase = AddAiPlayerUseCase(roomRepo, snapshotRepo, service, strategyRegistry())

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId)
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val aiId = result.value.aiId

        assertEquals(BuiltInAiStrategyKeys.BEGINNER, result.value.strategyKey)
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertEquals(BuiltInAiStrategyKeys.BEGINNER, updatedRoom.aiPlayerStrategyKeys[aiId])
    }

    /**
     * 驗證未登記或空白的 strategyKey 被拒絕，房間不新增 AI。
     */
    @Test
    fun `test add ai rejects strategy keys that are not registered`() = runTest {
        listOf("mymod:unknown", "", "x".repeat(100_000)).forEach { key ->
            val roomRepo = FakeRoomRepository()
            val useCase = AddAiPlayerUseCase(roomRepo, FakeRoomSnapshotRepository(), FakeRoomEventPublisher(), strategyRegistry())
            val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
            roomRepo.setRoom(room)

            val result = useCase(roomId, hostId, strategyKey = key)

            assertEquals(Outcome.Error(RoomError.UnknownAiStrategy(roomId)), result)
            assertEquals(room, roomRepo.getRoom(roomId))
        }
    }

    /**
     * 驗證明確傳入的 strategyKey 會原樣存入 aiPlayerStrategyKeys。
     */
    @Test
    fun `test add ai with explicit strategyKey stores it as-is`() = runTest {
        val roomRepo = FakeRoomRepository()
        val snapshotRepo = FakeRoomSnapshotRepository()
        val service = FakeRoomEventPublisher()
        val useCase = AddAiPlayerUseCase(roomRepo, snapshotRepo, service, strategyRegistry())

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId, strategyKey = "mymod:hard")
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val aiId = result.value.aiId

        assertEquals("mymod:hard", result.value.strategyKey)
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertEquals("mymod:hard", updatedRoom.aiPlayerStrategyKeys[aiId])
    }

    /**
     * 驗證當房間人數已達上限時，無法再新增 AI。
     */
    @Test
    fun `test add ai fails when room is full`() = runTest {
        val roomRepo = FakeRoomRepository()
        val snapshotRepo = FakeRoomSnapshotRepository()
        val service = FakeRoomEventPublisher()
        val useCase = AddAiPlayerUseCase(roomRepo, snapshotRepo, service, strategyRegistry())

        // 創建一個只有 1 人的房間配置，並填滿它
        val fullConfig = FakeMahjongRuleConfig(maxPlayers = 1)
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(fullConfig), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /**
     * 驗證非房主玩家無法新增 AI。
     */
    @Test
    fun `test add ai fails when operator is not host`() = runTest {
        val roomRepo = FakeRoomRepository()
        val snapshotRepo = FakeRoomSnapshotRepository()
        val service = FakeRoomEventPublisher()
        val useCase = AddAiPlayerUseCase(roomRepo, snapshotRepo, service, strategyRegistry())

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, guestId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /**
     * 建立登記了本測試用到的策略 key 的 registry。策略本身不會被建立。
     *
     * @return 已凍結的策略 registry。
     */
    private fun strategyRegistry(): MahjongAiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = emptyAiStrategyServices()).apply {
        setOf(BuiltInAiStrategyKeys.BEGINNER, "mahjongcraft:random", "mymod:hard").forEach { key ->
            register(MahjongAiStrategyDefinition(key) { error("Strategies are not created in this test") })
        }
        freeze()
    }
}
