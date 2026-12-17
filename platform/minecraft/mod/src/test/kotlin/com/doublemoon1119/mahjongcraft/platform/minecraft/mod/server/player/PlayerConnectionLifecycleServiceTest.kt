package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewRequester
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [PlayerConnectionLifecycleService] 的斷線政策、重連取消與重連快照補送測試。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerConnectionLifecycleServiceTest {
    /** `KEEP_SEAT` 不得移除等待室玩家。 */
    @Test
    fun `test keep seat policy preserves waiting room membership`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.KEEP_SEAT)

        fixture.service.onDisconnected(fixture.playerId)
        advanceUntilIdle()

        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** `LEAVE_IMMEDIATELY` 應在玩家斷線後立即呼叫等待室離開流程。 */
    @Test
    fun `test immediate policy removes disconnected waiting room player`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY)

        fixture.service.onDisconnected(fixture.playerId)
        advanceUntilIdle()

        assertNull(fixture.memberships.getVenueId(fixture.playerId))
        assertNull(fixture.roomRepository.getRoom(fixture.tableId)?.playerIds?.find { it == fixture.playerId })
    }

    /** `LEAVE_AFTER_TIMEOUT` 只在完整寬限時間到期後移除玩家。 */
    @Test
    fun `test timeout policy removes player after grace period`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(4_999.milliseconds)
        runCurrent()
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))

        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /**
     * 斷線倒數以伺服器主執行緒派送器的時鐘計時，不看背景派送器：只推進主執行緒派送器的測試時鐘，到期限時仍會移出玩家。
     */
    @Test
    fun `test timeout counts on the server thread clock`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds, backgroundScheduler = TestCoroutineScheduler())

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(5.seconds)
        runCurrent()

        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 倒數到期的那一刻，重連先於到期的工作執行時，取消逾時離開，玩家留在等待室。 */
    @Test
    fun `test reconnect at the deadline before the expiry runs keeps the player`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(5.seconds)
        fixture.service.onConnected(fixture.playerId)
        advanceUntilIdle()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 關服時取消背景作用域後，倒數不再移出玩家。 */
    @Test
    fun `test shutdown cancels the pending timeout`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        fixture.timeoutScope.cancel()
        advanceTimeBy(10.seconds)
        runCurrent()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 進入停止、應用作用域關閉准入之後才到期的倒數不移出玩家。 */
    @Test
    fun `test a timeout expiring after the stop fence leaves nobody`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        fixture.appScope.closeAdmission()
        advanceTimeBy(10.seconds)
        runCurrent()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /**
     * 離開工作讀完玩家所屬場地、還沒取得場地時重連（中間沒有暫停）：取消的是離開工作，在取得場地時生效，玩家留在等待室。
     */
    @Test
    fun `test reconnect inside the leave before it takes the venue keeps the player`() = runTest {
        var reconnect: () -> Unit = {}
        val fixture = createFixture(
            policy = DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT,
            timeout = 5.seconds,
            onMembershipRead = { reconnect() },
        )
        reconnect = { fixture.service.onConnected(fixture.playerId) }

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(5.seconds)
        advanceUntilIdle()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 離開工作已開始、在讀取玩家所屬場地時暫停時重連，取消的是離開工作，玩家留在等待室。 */
    @Test
    fun `test reconnect while the leave is suspended on the membership lookup keeps the player`() = runTest {
        val reading = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()
        val fixture = createFixture(
            policy = DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT,
            timeout = 5.seconds,
            onMembershipRead = {
                reading.complete(Unit)
                proceed.await()
            },
        )

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(5.seconds)
        runCurrent()
        assertTrue(reading.isCompleted, "the leave is suspended on the membership lookup")
        fixture.service.onConnected(fixture.playerId)
        proceed.complete(Unit)
        advanceUntilIdle()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /**
     * 離開工作暫停時再次斷線：舊的離開工作被取消，新的倒數接手索引；舊工作結束時不移除新的倒數，新的倒數到期後照常移出玩家。
     */
    @Test
    fun `test a second disconnect during the leave replaces it and still leaves later`() = runTest {
        val firstRead = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        var reads = 0
        val fixture = createFixture(
            policy = DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT,
            timeout = 5.seconds,
            onMembershipRead = {
                if (reads++ == 0) {
                    firstRead.complete(Unit)
                    hold.await()
                }
            },
        )

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(5.seconds)
        runCurrent()
        assertTrue(firstRead.isCompleted)
        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))

        advanceTimeBy(5.seconds)
        runCurrent()
        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 玩家在寬限時間內重連時應取消逾時離開。 */
    @Test
    fun `test reconnect cancels pending timeout leave`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)

        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        advanceTimeBy(2.seconds)
        fixture.service.onConnected(fixture.playerId)
        advanceUntilIdle()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
    }

    /**
     * 客戶端主動請求（`mahjongcraft:request_snapshot`）時，要求觀察者同步對請求所在的連線重新開始同步，
     * 等待室與進行中的對局都一樣。觸發來源是請求，不是連線本身。
     */
    @Test
    fun `test snapshot request restarts replication for the waiting room and the game`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.KEEP_SEAT)

        fixture.service.onSnapshotRequested(fixture.reply)
        advanceUntilIdle()

        assertEquals(listOf(fixture.playerId), fixture.resendRequests)

        fixture.roomRepository.removeRoom(fixture.tableId)
        fixture.gameRepository.setTableState(
            state = FakeRiichiTableStateFactory.create(id = fixture.tableId, players = fixture.players, config = RiichiRuleConfig()),
        )
        fixture.service.onSnapshotRequested(fixture.reply)
        advanceUntilIdle()

        assertEquals(listOf(fixture.playerId, fixture.playerId), fixture.resendRequests)
    }

    /** 請求所在的連線已被同一位玩家的新連線取代時，不要求從頭同步。 */
    @Test
    fun `test snapshot request from a replaced connection does not restart replication`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.KEEP_SEAT)
        val newListener = WorldRuntimeTestSupport.listener(WorldRuntimeTestSupport.player(fixture.playerId))
        fixture.connections.connect(MinecraftObserverConnection(newListener, fixture.playerId))

        fixture.service.onSnapshotRequested(fixture.reply)
        advanceUntilIdle()

        assertEquals(emptyList(), fixture.resendRequests)
    }

    /** 進行中的 Game 不受斷線離開政策影響。 */
    @Test
    fun `test active game always keeps disconnected player membership`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY)
        fixture.roomRepository.removeRoom(fixture.tableId)
        fixture.gameRepository.setTableState(FakeRiichiTableStateFactory.create(id = fixture.tableId, config = RiichiRuleConfig()))

        fixture.service.onDisconnected(fixture.playerId)
        advanceUntilIdle()

        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 沒有 membership 的玩家斷線時不得改動任何房間。 */
    @Test
    fun `test disconnected player without membership is ignored`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY)
        fixture.memberships.release(fixture.playerId, fixture.tableId)

        fixture.service.onDisconnected(fixture.playerId)
        advanceUntilIdle()

        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
    }

    /** 後續斷線事件應讀取熱重載後的政策。 */
    @Test
    fun `test subsequent disconnect uses replaced config`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.KEEP_SEAT)
        fixture.configState.replace(
            config = MinecraftServerConfig(disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY),
        )

        fixture.service.onDisconnected(fixture.playerId)
        advanceUntilIdle()

        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 已排程工作應保留斷線當下的 timeout，不受後續設定替換影響。 */
    @Test
    fun `test pending timeout keeps scheduling config snapshot`() = runTest {
        val fixture = createFixture(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, timeout = 5.seconds)
        fixture.service.onDisconnected(fixture.playerId)
        runCurrent()
        fixture.configState.replace(
            config = MinecraftServerConfig(
                disconnectedPlayerPolicy = DisconnectedPlayerPolicy.KEEP_SEAT,
                disconnectedPlayerTimeout = 300.seconds,
            ),
        )

        advanceTimeBy(5.seconds)
        runCurrent()

        assertNull(fixture.memberships.getVenueId(fixture.playerId))
    }

    /**
     * 建立使用目前測試 scheduler 的斷線政策測試資料。
     *
     * @param policy 本次測試套用的斷線政策。
     * @param timeout 逾時離開的寬限時間。
     * @param backgroundScheduler 背景派送器使用的時鐘；省略時與其他派送器共用測試的時鐘。
     * @param onMembershipRead 受測服務每次讀取玩家所屬場地之後呼叫，測試可以在這裡暫停離開工作。
     * @return 包含受測服務與測試 repository 的 fixture。
     */
    private suspend fun TestScope.createFixture(
        policy: DisconnectedPlayerPolicy,
        timeout: Duration = 300.seconds,
        backgroundScheduler: TestCoroutineScheduler = testScheduler,
        onMembershipRead: suspend () -> Unit = {},
    ): Fixture {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestCoroutineDispatchers(default = StandardTestDispatcher(backgroundScheduler), io = dispatcher, main = dispatcher)
        val scope = ServerLifecycleAppCoroutineScope(dispatchers)
        val store = AuthoritativeStateStore()
        val roomRepository = RoomRepositoryImpl(store)
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val memberships = PlayerMembershipRepositoryImpl()
        val tableId = Uuid.random()
        val hostId = Uuid.random()
        val playerId = Uuid.random()
        val players = listOf(
            FakeMahjongPlayerFactory.create(id = hostId),
            FakeMahjongPlayerFactory.create(id = playerId),
        )
        roomRepository.setRoom(
            room = Room(
                id = tableId,
                hostId = hostId,
                gameConfig = GameConfig(FakeMahjongRuleConfig()),
                playerIds = listOf(hostId, playerId),
            ),
        )
        memberships.claim(playerId, tableId)
        val leaveRoom = LeaveRoomUseCase(
            roomRepository = roomRepository,
            membershipRepository = memberships,
        )
        val configState = MinecraftServerConfigState(
            initialConfig = MinecraftServerConfig(
                disconnectedPlayerPolicy = policy,
                disconnectedPlayerTimeout = timeout,
            ),
        )
        val resendRequests = mutableListOf<Uuid>()
        val listener = WorldRuntimeTestSupport.listener(WorldRuntimeTestSupport.player(playerId))
        val connections = ObserverConnectionRegistry().apply { connect(MinecraftObserverConnection(listener, playerId)) }
        val timeoutScope = SessionBackgroundScope(dispatchers)
        val service = PlayerConnectionLifecycleService(
            scope = scope,
            timeoutScope = timeoutScope,
            dispatchers = dispatchers,
            configState = configState,
            authority = testServerSessionAuthority(
                store = store,
                memberships = object : PlayerMembershipRepository by memberships {
                    override suspend fun getVenueId(playerId: Uuid): Uuid? = memberships.getVenueId(playerId).also { onMembershipRead() }
                },
                games = gameRepository,
                rooms = roomRepository,
            ),
            leaveRoom = leaveRoom,
            playerIdentityStore = ServerPlayerIdentityStore(ServerHolder()),
            observerViews = object : ObserverViewRequester {
                override fun requestInitialization(connection: ObserverConnection) {
                    resendRequests += connection.observerId
                }

                override fun requestRefresh(venueId: Uuid) = Unit
            },
            connections = connections,
        )
        return Fixture(
            service = service,
            configState = configState,
            roomRepository = roomRepository,
            gameRepository = gameRepository,
            memberships = memberships,
            tableId = tableId,
            playerId = playerId,
            players = players,
            reply = replyTarget(listener),
            resendRequests = resendRequests,
            connections = connections,
            timeoutScope = timeoutScope,
            appScope = scope,
        )
    }

    /**
     * 建立一個只帶玩家身分的回覆對象。測試的自動操作送出器只記錄身分，不實際送出。
     *
     * @param listener 送出請求的連線。
     * @return 回覆對象。
     */
    private fun replyTarget(listener: ServerGamePacketListenerImpl): PlayerReplyTarget = PlayerReplyTarget(
        gate = WorldRuntimeTestSupport.allocate(WorldReplyGate::class.java),
        server = WorldRuntimeTestSupport.server(),
        listener = listener,
    )

    /**
     * 測試中共用的斷線服務與權威 repository。
     *
     * @property service 受測連線生命週期服務。
     * @property configState 可替換的有效設定 state。
     * @property roomRepository Room repository。
     * @property gameRepository Game repository。
     * @property memberships 玩家唯一桌子歸屬 repository。
     * @property tableId 測試麻將桌 UUID。
     * @property playerId 測試玩家 UUID。
     * @property players 測試房主與測試玩家組成的固定玩家清單，供對局測試建立 [FakeTableStateFactory] 用。
     * @property reply 測試玩家的回覆對象。
     * @property resendRequests 已要求從頭同步的連線所屬玩家。
     * @property connections 玩家目前的連線。
     * @property timeoutScope 斷線倒數所在的背景作用域，測試以取消它模擬關服。
     * @property appScope 離開工作所在的應用作用域，測試以關閉它的准入模擬進入停止。
     */
    private data class Fixture(
        val service: PlayerConnectionLifecycleService,
        val configState: MinecraftServerConfigState,
        val roomRepository: RoomRepositoryImpl,
        val gameRepository: GameRepositoryImpl,
        val memberships: PlayerMembershipRepositoryImpl,
        val tableId: Uuid,
        val playerId: Uuid,
        val players: List<MahjongPlayer>,
        val reply: PlayerReplyTarget,
        val resendRequests: List<Uuid>,
        val connections: ObserverConnectionRegistry,
        val timeoutScope: SessionBackgroundScope,
        val appScope: ServerLifecycleAppCoroutineScope,
    )
}
