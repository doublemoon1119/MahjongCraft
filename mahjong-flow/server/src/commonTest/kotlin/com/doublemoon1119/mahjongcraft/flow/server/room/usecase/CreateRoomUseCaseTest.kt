package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.testRoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * [CreateRoomUseCase] 的單元測試類別。
 *
 * 驗證創建房間的業務邏輯，包含資料持久化與房主的桌子歸屬。
 */
class CreateRoomUseCaseTest {

    /** 測試房間的識別碼。 */
    private val roomId: Uuid = Uuid.random()

    /** 測試房間房主的玩家識別碼。 */
    private val hostId: Uuid = Uuid.random()

    /** 測試房間使用的規則設定。 */
    private val config: MahjongRuleConfig = FakeMahjongRuleConfig()

    /** 測試創建房間是否能正確持久化資料，並讓房主歸屬這張桌子。 */
    @Test
    fun `test create room persists the room and claims the host`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val roomRepo = RoomRepositoryImpl(store)
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = CreateRoomUseCase(store, memberships, testRoomAiStrategies())

        val result = useCase(roomId, hostId, GameConfig(config))
        assertTrue(result is Outcome.Success, "Expected Success but got $result")

        val savedRoom = roomRepo.getRoom(roomId)
        assertNotNull(savedRoom, "The created room should be persisted.")
        assertEquals(hostId, savedRoom.hostId, "The host ID should match.")
        assertTrue(savedRoom.aiPlayerStrategyKeys.isEmpty(), "A regular host must remain human.")
        assertTrue(savedRoom.readyPlayerIds.isEmpty(), "A regular host must remain unready.")

        assertEquals(roomId, memberships.getVenueId(hostId), "The host should belong to the created table.")
    }

    /** 驗證明確指定的 AI 房主在建立房間時保存策略與準備狀態。 */
    @Test
    fun `test create room with an ai host preserves strategy and readiness`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val useCase = CreateRoomUseCase(
            authoritativeStateStore = store,
            membershipRepository = PlayerMembershipRepositoryImpl(),
            aiStrategies = testRoomAiStrategies("test:host_ai"),
        )
        val strategyKey = "test:host_ai"
        val result = useCase(roomId, hostId, GameConfig(config), hostAiStrategyKey = strategyKey)
        assertTrue(result is Outcome.Success, "An AI host room should be created.")
        val savedRoom = assertNotNull(store.getRoom(roomId))
        assertEquals(mapOf(hostId to strategyKey), savedRoom.aiPlayerStrategyKeys)
        assertTrue(savedRoom.readyPlayerIds.isEmpty(), "The host must remain outside the readiness collection.")
        assertEquals(listOf(hostId), savedRoom.playerIds)
    }

    /** AI 房主的策略沒有登記或不適用規則時不建立房間，房主也不占用場地。 */
    @Test
    fun `an ai host with an unusable strategy creates no room`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val memberships = PlayerMembershipRepositoryImpl()
        val useCase = CreateRoomUseCase(store, memberships, testRoomAiStrategies(ruleBoundKeys = mapOf("test:other_rule_ai" to setOf("test:rule_9"))))

        assertEquals(Outcome.Error(RoomError.UnknownAiStrategy(roomId)), useCase(roomId, hostId, GameConfig(config), hostAiStrategyKey = "test:missing"))
        assertEquals(Outcome.Error(RoomError.AiStrategyNotForRule(roomId)), useCase(roomId, hostId, GameConfig(config), hostAiStrategyKey = "test:other_rule_ai"))

        assertEquals(null, store.getRoom(roomId))
        assertEquals(null, memberships.getVenueId(hostId))
    }

    /** 測試當房間 ID 已存在時，應回傳 [RoomError.RoomAlreadyExists]。 */
    @Test
    fun `test create room fails when room id already exists`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val roomRepo = RoomRepositoryImpl(store)
        val useCase = CreateRoomUseCase(store, PlayerMembershipRepositoryImpl(), testRoomAiStrategies())

        val existingRoom = Room(
            id = roomId,
            hostId = Uuid.random(),
            gameConfig = GameConfig(config),
        )
        roomRepo.setRoom(existingRoom)

        val result = useCase(roomId, hostId, GameConfig(config))
        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.RoomAlreadyExists(roomId), result.error)
    }

    /** 測試當該識別碼已有進行中的對局時，應回傳 [RoomError.GameAlreadyInProgress]，且不應建立房間。 */
    @Test
    fun `test create room fails when game already in progress`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val roomRepo = RoomRepositoryImpl(store)
        val gameRepo = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val useCase = CreateRoomUseCase(store, PlayerMembershipRepositoryImpl(), testRoomAiStrategies())

        gameRepo.setTableState(FakeTableStateFactory.create(id = roomId))

        val result = useCase(roomId, hostId, GameConfig(config))

        assertTrue(result is Outcome.Error)
        assertEquals(RoomError.GameAlreadyInProgress(roomId), result.error)
        assertEquals(null, roomRepo.getRoom(roomId), "No room should be created when a game is already in progress.")
    }

    /** 玩家已占用其他場地時不得建立第二個房間。 */
    @Test
    fun `test create room fails when host belongs to another table`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val roomRepo = RoomRepositoryImpl(store)
        val memberships = PlayerMembershipRepositoryImpl()
        val otherVenueId = Uuid.random()
        memberships.claim(hostId, otherVenueId)
        val useCase = CreateRoomUseCase(
            authoritativeStateStore = store,
            membershipRepository = memberships,
            aiStrategies = testRoomAiStrategies(),
        )

        val result = useCase(roomId, hostId, GameConfig(config))

        assertEquals(Outcome.Error(RoomError.PlayerAlreadyInAnotherGame(hostId, otherVenueId)), result)
        assertEquals(null, roomRepo.getRoom(roomId))
        assertEquals(otherVenueId, memberships.getVenueId(hostId))
    }

    /** 同一玩家的另一個建立請求已讓他成為房主時，這次建立失敗不釋放他的歸屬。 */
    @Test
    fun `a failed duplicate create keeps the membership of the create that succeeded`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        RoomRepositoryImpl(store).setRoom(Room(id = roomId, hostId = hostId, gameConfig = GameConfig(config), playerIds = listOf(hostId)))
        val memberships = PlayerMembershipRepositoryImpl()
        memberships.claim(hostId, roomId)
        val useCase = CreateRoomUseCase(
            authoritativeStateStore = store,
            membershipRepository = memberships,
            aiStrategies = testRoomAiStrategies(),
        )

        val result = useCase(roomId, hostId, GameConfig(config))

        assertEquals(Outcome.Error(RoomError.RoomAlreadyExists(roomId)), result)
        assertEquals(roomId, memberships.getVenueId(hostId))
    }
}
