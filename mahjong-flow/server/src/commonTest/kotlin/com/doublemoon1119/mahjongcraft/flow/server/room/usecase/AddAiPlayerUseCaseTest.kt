package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.testRoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.testRuleModuleId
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
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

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
    }

    /**
     * 驗證不傳 strategyKey 時，預設存入初級 [BuiltInAiStrategyKeys.BEGINNER]。
     */
    @Test
    fun `test add ai without strategyKey defaults to the beginner strategy`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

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

    /** 房間的規則指定了預設策略時，不傳 strategyKey 的 AI 使用它。 */
    @Test
    fun `an AI without a strategy uses the default of the room's rule`() = runTest {
        val roomRepo = FakeRoomRepository()
        val rule = testRuleModuleId(config)
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies(ruleBoundKeys = mapOf("test:own" to setOf(rule)), ruleDefaults = mapOf(rule to "test:own")))
        roomRepo.setRoom(Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId)))

        val result = useCase(roomId, hostId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals("test:own", result.value.strategyKey)
        assertEquals("test:own", roomRepo.getRoom(roomId)?.aiPlayerStrategyKeys?.get(result.value.aiId))
    }

    /**
     * 驗證未登記或空白的 strategyKey 被拒絕，房間不新增 AI。
     */
    @Test
    fun `test add ai rejects strategy keys that are not registered`() = runTest {
        listOf("mymod:unknown", "", "x".repeat(100_000)).forEach { key ->
            val roomRepo = FakeRoomRepository()
            val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))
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
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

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
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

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
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)

        val result = useCase(roomId, guestId)
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /** 不適用房間規則的策略被拒絕，房間沒有變化。 */
    @Test
    fun `a strategy made for another rule cannot be added`() = runTest {
        val roomRepo = FakeRoomRepository()
        val room = Room(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)), listOf(hostId))
        roomRepo.setRoom(room)
        val useCase = AddAiPlayerUseCase(roomRepo, testRoomAiStrategies(ruleBoundKeys = mapOf("test:one" to setOf("test:rule_1"), "test:two" to setOf("test:rule_2"))))

        assertEquals(Outcome.Error(RoomError.AiStrategyNotForRule(roomId)), useCase(roomId, hostId, "test:two"))
        assertEquals(room, roomRepo.getRoom(roomId))

        assertTrue(useCase(roomId, hostId, "test:one") is Outcome.Success)
    }
}
