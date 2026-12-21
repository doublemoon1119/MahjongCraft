package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.AiStrategyReplacement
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
 * [UpdateConfigUseCase] 的單元測試類別。
 *
 * 驗證房間配置更新的業務邏輯，包含權限校驗與設定的寫入。
 */
class UpdateConfigUseCaseTest {

    /** 受測房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 受測房間目前的規則設定。 */
    private val initialConfig: MahjongRuleConfig = FakeMahjongRuleConfig()

    /** 更新後的規則設定。 */
    private val newConfig: MahjongRuleConfig = FakeMahjongRuleConfig()

    /**
     * 測試房主成功更新配置，並驗證房間資料寫入新的設定。
     */
    @Test
    fun `test host updates config successfully`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())

        val guestId = Uuid.random()
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(initialConfig),
            playerIds = listOf(hostId, guestId),
        )
        roomRepo.setRoom(room)

        // Act: 房主發起配置更新
        val result = useCase(roomId, hostId, GameConfig(newConfig))
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(newConfig, result.value.room.gameConfig.ruleConfig, "Should return the config that was applied.")

        // Assert: 檢查持久化數據是否更新
        val updatedRoom = roomRepo.getRoom(roomId)
        assertNotNull(updatedRoom)
        assertEquals(newConfig, updatedRoom.gameConfig.ruleConfig, "Room config in repository should be updated.")
    }

    /**
     * 驗證非房主嘗試修改設定時回傳錯誤結果，且房間設定維持不變。
     */
    @Test
    fun `test update config fails when operator is not host`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())

        val guestId = Uuid.random()
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(initialConfig), playerIds = listOf(hostId, guestId))
        roomRepo.setRoom(room)

        // Act & Assert: 客場玩家嘗試修改配置
        val result = useCase(roomId, guestId, GameConfig(newConfig))
        assertTrue(result is Outcome.Error, "Expected Error but got $result")

        // 驗證配置維持原樣
        val roomInRepo = roomRepo.getRoom(roomId)
        assertEquals(initialConfig, roomInRepo?.gameConfig?.ruleConfig, "Config should remain unchanged after failed update.")
    }

    /** 指定的房間實例已換掉時以版面衝突拒絕，換上的房間不被寫入；實例相符時照常更新。 */
    @Test
    fun `an update for another room instance is refused`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())
        val room = Room(id = roomId, hostId = hostId, gameConfig = GameConfig(initialConfig), playerIds = listOf(hostId))
        roomRepo.setRoom(room)

        assertEquals(
            expected = Outcome.Error(RoomError.RoomLayoutConflict(roomId)),
            actual = useCase(roomId, hostId, GameConfig(newConfig), expectedInstanceId = Uuid.random()),
        )
        assertEquals(room, roomRepo.getRoom(roomId))
        assertEquals(
            expected = Outcome.Success(UpdateConfigResult(room.copy(gameConfig = GameConfig(newConfig)), room.gameConfig, emptyList())),
            actual = useCase(roomId, hostId, GameConfig(newConfig), expectedInstanceId = room.admission.instanceId),
        )
    }

    /**
     * 驗證更新不存在的房間時回傳錯誤結果。
     */
    @Test
    fun `test update config fails when room does not exist`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())

        // Act & Assert
        val result = useCase(roomId, hostId, GameConfig(newConfig))
        assertTrue(result is Outcome.Error, "Expected Error but got $result")
    }

    /** 變更規則設定時清除人類玩家的準備狀態並保留 AI 玩家狀態。 */
    @Test
    fun `changed config clears human ready state but preserves AI ready state`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        roomRepo.setRoom(
            room = Room(
                id = roomId,
                hostId = hostId,
                gameConfig = GameConfig(initialConfig),
                playerIds = listOf(hostId, humanId, aiId),
                readyPlayerIds = listOf(humanId, aiId),
                aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:default"),
            ),
        )

        assertTrue(useCase(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2))) is Outcome.Success)

        assertEquals(listOf(aiId), roomRepo.getRoom(roomId)?.readyPlayerIds)
    }

    /** 新設定的人數上限低於現有人數時，整筆更新應被拒絕。 */
    @Test
    fun `config with smaller maximum player count is rejected atomically`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())
        val original = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(initialConfig),
            playerIds = listOf(hostId, Uuid.random(), Uuid.random()),
        )
        roomRepo.setRoom(original)

        val result = useCase(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minPlayers = 2, maxPlayers = 2)))

        assertTrue(result is Outcome.Error)
        assertEquals(original.gameConfig, roomRepo.getRoom(roomId)?.gameConfig)
    }

    /** 停用旁觀時將旁觀者手牌可見度一併限制為隱藏。 */
    @Test
    fun `disabling spectating also hides spectator hands`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())
        roomRepo.setRoom(Room(roomId, hostId, GameConfig(initialConfig), listOf(hostId)))
        val contradictory = GameConfig(
            ruleConfig = newConfig,
            flowConfig = GameFlowConfig(
                spectatingPolicy = SpectatingPolicy.DISABLED,
                spectatorHandVisibility = SpectatorHandVisibility.REVEALED,
            ),
        )

        val result = useCase(roomId, hostId, contradictory)

        assertTrue(result is Outcome.Success)
        assertEquals(SpectatorHandVisibility.HIDDEN, result.value.room.gameConfig.flowConfig.spectatorHandVisibility)
        assertEquals(SpectatorHandVisibility.HIDDEN, roomRepo.getRoom(roomId)?.gameConfig?.flowConfig?.spectatorHandVisibility)
    }

    /** 改成策略不適用的規則時，同一次寫入把那位 AI 改成預設策略；適用所有規則與沒有登記的策略不變，改回原規則也不恢復。 */
    @Test
    fun `a rule change moves AI players off strategies made for other rules`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies("test:any", ruleBoundKeys = mapOf("test:rule_one_only" to setOf("test:rule_1"))))
        val (bound, any, missing) = List(3) { Uuid.random() }
        val original = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
            playerIds = listOf(hostId, bound, any, missing),
            readyPlayerIds = listOf(bound, any, missing),
            aiPlayerStrategyKeys = mapOf(bound to "test:rule_one_only", any to "test:any", missing to "test:missing"),
        )
        roomRepo.setRoom(original)
        val changed = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2))

        val result = useCase(roomId, hostId, changed)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(original.gameConfig, result.value.previousConfig)
        assertEquals(roomRepo.getRoom(roomId), result.value.room)
        assertEquals(listOf(AiStrategyReplacement(bound, "test:rule_one_only", BuiltInAiStrategyKeys.BEGINNER)), result.value.strategyReplacements)
        val expectedKeys = mapOf(bound to BuiltInAiStrategyKeys.BEGINNER, any to "test:any", missing to "test:missing")
        assertEquals(expectedKeys, result.value.room.aiPlayerStrategyKeys)
        assertTrue(result.value.room.canStart, "AI players must stay ready after their strategy changed.")

        val back = useCase(roomId, hostId, original.gameConfig)

        assertTrue(back is Outcome.Success, "Expected Success but got $back")
        assertEquals(emptyList(), back.value.strategyReplacements)
        assertEquals(expectedKeys, roomRepo.getRoom(roomId)?.aiPlayerStrategyKeys)
    }

    /** 新規則指定了預設策略時，不適用的 AI 改用它；原本就適用的 AI 不變。 */
    @Test
    fun `a rule change uses the default strategy of the new rule`() = runTest {
        val roomRepo = FakeRoomRepository()
        val strategies = testRoomAiStrategies(
            "test:any",
            ruleBoundKeys = mapOf("test:rule_one_only" to setOf("test:rule_1"), "test:rule_two_default" to setOf("test:rule_2")),
            ruleDefaults = mapOf("test:rule_2" to "test:rule_two_default"),
        )
        val (bound, any) = List(2) { Uuid.random() }
        val room = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
            playerIds = listOf(hostId, bound, any),
            aiPlayerStrategyKeys = mapOf(bound to "test:rule_one_only", any to "test:any"),
        )
        roomRepo.setRoom(room)

        val result = UpdateConfigUseCase(roomRepo, strategies)(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(listOf(AiStrategyReplacement(bound, "test:rule_one_only", "test:rule_two_default")), result.value.strategyReplacements)
        assertEquals(mapOf(bound to "test:rule_two_default", any to "test:any"), roomRepo.getRoom(roomId)?.aiPlayerStrategyKeys)
    }

    /** 更新被拒絕時不更換任何策略。 */
    @Test
    fun `a rejected rule change keeps every strategy`() = runTest {
        val roomRepo = FakeRoomRepository()
        val useCase = UpdateConfigUseCase(roomRepo, testRoomAiStrategies(ruleBoundKeys = mapOf("test:rule_one_only" to setOf("test:rule_1"))))
        val aiIds = List(2) { Uuid.random() }
        val original = Room(
            id = roomId,
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
            playerIds = listOf(hostId) + aiIds,
            aiPlayerStrategyKeys = aiIds.associateWith { "test:rule_one_only" },
        )
        roomRepo.setRoom(original)

        assertTrue(useCase(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2, minPlayers = 2, maxPlayers = 2))) is Outcome.Error)
        assertEquals(original, roomRepo.getRoom(roomId))
    }

    /** AI 當房主時，更新設定後房主不進入準備集合，房間仍可開局。 */
    @Test
    fun `a room hosted by an AI can still start after a config change`() = runTest {
        val roomRepo = FakeRoomRepository()
        val aiIds = List(3) { Uuid.random() }
        roomRepo.setRoom(
            room = Room(
                id = roomId,
                hostId = hostId,
                gameConfig = GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 1)),
                playerIds = listOf(hostId) + aiIds,
                readyPlayerIds = aiIds,
                aiPlayerStrategyKeys = (listOf(hostId) + aiIds).associateWith { BuiltInAiStrategyKeys.BEGINNER },
            ),
        )

        val result = UpdateConfigUseCase(roomRepo, testRoomAiStrategies())(roomId, hostId, GameConfig(FakeMahjongRuleConfig(minimumWinConstraint = 2)))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(aiIds, result.value.room.readyPlayerIds)
        assertTrue(result.value.room.canStart)
    }
}
