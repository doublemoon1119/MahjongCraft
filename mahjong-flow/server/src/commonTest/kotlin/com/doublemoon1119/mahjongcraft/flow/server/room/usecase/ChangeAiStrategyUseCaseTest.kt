package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.FakeRoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.testRoomAiStrategies
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [ChangeAiStrategyUseCase] 的單元測試類別。
 */
class ChangeAiStrategyUseCaseTest {

    /** 測試房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 測試房間房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 測試房間使用的規則設定。 */
    private val config: MahjongRuleConfig = FakeMahjongRuleConfig()

    /**
     * 測試未登記的策略 key 被拒絕，AI 維持原本的策略。
     */
    @Test
    fun `test change ai strategy rejects strategy keys that are not registered`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))
        val aiId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, aiId),
            readyPlayerIds = listOf(aiId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
        )
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId, aiId, "mymod:unknown")

        assertEquals(Outcome.Error(RoomError.UnknownAiStrategy(roomId)), result)
        assertEquals(room, roomRepo.getRoom(roomId))
    }

    /**
     * 測試房主成功替房間內的 AI 更換策略。
     */
    @Test
    fun `test host changes ai strategy successfully`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val aiId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, aiId),
            readyPlayerIds = listOf(aiId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
        )
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId, aiId, "mymod:hard")
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals("mahjongcraft:random", result.value, "Should return the strategy key that was in effect before the change.")

        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertEquals("mymod:hard", updatedRoom.aiPlayerStrategyKeys[aiId])
    }

    /**
     * 測試對不存在的房間執行更換策略時，應回傳 [RoomError.RoomNotFound]。
     */
    @Test
    fun `test change ai strategy fails when room does not exist`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val result = useCase(roomId, hostId, Uuid.random(), "mahjongcraft:random")
        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.RoomNotFound(roomId), result.error)
    }

    /**
     * 測試非房主玩家無法更換 AI 策略。
     */
    @Test
    fun `test change ai strategy fails when operator is not host`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val guestId = Uuid.random()
        val aiId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, guestId, aiId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
        )
        roomRepo.setRoom(room)

        val result = useCase(roomId, guestId, aiId, "mymod:hard")
        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.NotHost(guestId), result.error)
    }

    /**
     * 測試目標玩家不在房間內時，應回傳 [RoomError.PlayerNotInRoom]。
     */
    @Test
    fun `test change ai strategy fails when target not in room`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        val strangerId = Uuid.random()
        val result = useCase(roomId, hostId, strangerId, "mymod:hard")
        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.PlayerNotInRoom(strangerId, roomId), result.error)
    }

    /**
     * 測試目標玩家在房間內但不是 AI 時，應回傳 [RoomError.NotAiPlayer]。
     */
    @Test
    fun `test change ai strategy fails when target is not ai`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))

        val guestId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, guestId),
        )
        roomRepo.setRoom(room)

        val result = useCase(roomId, hostId, guestId, "mymod:hard")
        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.NotAiPlayer(guestId, roomId), result.error)
    }

    /** 指定的房間實例已換掉時以版面衝突拒絕，房間不被寫入；實例相符時照常更換。 */
    @Test
    fun `a change for another room instance is refused`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies("mahjongcraft:random", "mymod:hard"))
        val aiId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(config),
            playerIds = listOf(hostId, aiId),
            readyPlayerIds = listOf(aiId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
        )
        roomRepo.setRoom(room)

        assertEquals(
            expected = Outcome.Error(RoomError.RoomLayoutConflict(roomId)),
            actual = useCase(roomId, hostId, aiId, "mymod:hard", expectedInstanceId = Uuid.random()),
        )
        assertEquals(room, roomRepo.getRoom(roomId))
        assertEquals(
            expected = Outcome.Success("mahjongcraft:random"),
            actual = useCase(roomId, hostId, aiId, "mymod:hard", expectedInstanceId = room.admission.instanceId),
        )
        assertEquals("mymod:hard", roomRepo.getRoom(roomId)?.aiPlayerStrategyKeys?.get(aiId))
    }

    /** 不適用房間規則的策略被拒絕，AI 維持原本的策略。 */
    @Test
    fun `a strategy made for another rule cannot be chosen`() = runTest {
        val roomRepo = FakeRoomRepository()
        val aiId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
            playerIds = listOf(hostId, aiId),
            readyPlayerIds = listOf(aiId),
            aiPlayerStrategyKeys = mapOf(aiId to BuiltInAiStrategyKeys.BEGINNER),
        )
        roomRepo.setRoom(room)
        val useCase = ChangeAiStrategyUseCase(roomRepo, testRoomAiStrategies(ruleBoundKeys = mapOf("test:two" to setOf("test:rule_2"))))

        assertEquals(Outcome.Error(RoomError.AiStrategyNotForRule(roomId)), useCase(roomId, hostId, aiId, "test:two"))
        assertEquals(room, roomRepo.getRoom(roomId))
    }
}
