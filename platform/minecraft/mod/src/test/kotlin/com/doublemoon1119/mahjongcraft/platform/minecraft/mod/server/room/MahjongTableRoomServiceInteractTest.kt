package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipClaimResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableLayoutFitChecker
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.minecraft.world.level.block.entity.ChestBlockEntity
import java.lang.reflect.Proxy
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 驗證已在桌上的玩家右鍵麻將桌時重新認領這張桌子、認領衝突時的回覆，以及開局時的房間檢查。 */
@OptIn(ExperimentalCoroutinesApi::class)
class MahjongTableRoomServiceInteractTest {
    /** 對局中與等待室中已入座的玩家右鍵桌子時取回這張桌子的歸屬，不另外收到回覆。 */
    @Test
    fun `a seated player reclaims the table`() = runTest {
        VenueKind.entries.forEach { kind ->
            val fixture = Fixture(this, kind)

            fixture.interact()

            assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId), "venue=$kind")
            assertEquals(emptyList(), fixture.feedback, "venue=$kind")
        }
    }

    /** 對局中與等待室中已入座的玩家仍屬於另一張桌子時，收到已在其他牌局中的回覆，歸屬維持不變。 */
    @Test
    fun `a seated player held by another table is told so`() = runTest {
        VenueKind.entries.forEach { kind ->
            val fixture = Fixture(this, kind)
            val otherVenueId = Uuid.random()
            fixture.memberships.claim(fixture.playerId, otherVenueId)

            fixture.interact()

            assertEquals(otherVenueId, fixture.memberships.getVenueId(fixture.playerId), "venue=$kind")
            assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.PlayerAlreadyInGame), fixture.feedback, "venue=$kind")
        }
    }

    /** 讀到玩家在桌上之後、認領之前玩家已被移出時，不認領這張桌子，也不回覆。 */
    @Test
    fun `a player removed before the claim does not reclaim the table`() = runTest {
        VenueKind.entries.forEach { kind ->
            val fixture = Fixture(this, kind)
            fixture.beforeClaim = { fixture.removePlayer() }

            fixture.interact()

            assertNull(fixture.memberships.getVenueId(fixture.playerId), "venue=$kind")
            assertEquals(emptyList(), fixture.feedback, "venue=$kind")
        }
    }

    /** 讀到玩家在桌上之後、認領之前玩家已離開並加入另一張桌子時，不回覆已在其他牌局中，歸屬維持另一張桌子。 */
    @Test
    fun `a player who moved to another table before the claim gets no conflict reply`() = runTest {
        VenueKind.entries.forEach { kind ->
            val fixture = Fixture(this, kind)
            val otherVenueId = Uuid.random()
            fixture.beforeClaim = {
                fixture.removePlayer()
                fixture.memberships.claim(fixture.playerId, otherVenueId)
            }

            fixture.interact()

            assertEquals(otherVenueId, fixture.memberships.getVenueId(fixture.playerId), "venue=$kind")
            assertEquals(emptyList(), fixture.feedback, "venue=$kind")
        }
    }

    /** 玩家所在的房間不是指定的狀態時拒絕開局，回覆版面衝突，不往下檢查：另一個實例，或同一個實例但中間有一場結束。 */
    @Test
    fun `a start for another room state is refused`() = runTest {
        listOf<(Room) -> Room>(
            { it.copy(admission = it.admission.copy(instanceId = Uuid.random())) },
            { it.copy(lastMatchId = Uuid.random()) },
        ).forEach { change ->
            val fixture = Fixture(this, VenueKind.ROOM)

            fixture.start(expectedRoom = { change(it) })

            assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.RoomLayoutConflict), fixture.feedback)
        }
    }

    /** 世界暫停時拒絕開局並提示稍後再試，房間不變。 */
    @Test
    fun `a start while the world is paused is refused`() = runTest {
        val fixture = Fixture(this, VenueKind.ROOM, admittedChecks = 0)

        fixture.start(expectedRoom = { it })

        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.WorldPaused), fixture.feedback)
        assertEquals(fixture.seatedRoom, fixture.currentRoom())
    }

    /**
     * 通過第一次檢查之後才不准許遊戲推進時，在入座與開局之前停下並提示稍後再試，權威狀態與玩家歸屬不變。
     *
     * 開局操作沒有接上任何依賴，流程走到那裡就會失敗。
     */
    @Test
    fun `a start is refused when admission closes after the first check`() = runTest {
        val fixture = Fixture(this, VenueKind.GAME, admittedChecks = 1)

        fixture.startWithoutRoom()

        assertEquals(listOf<MinecraftPlayerFeedback>(MinecraftPlayerFeedback.WorldPaused), fixture.feedback)
        assertEquals(2, fixture.admissionChecks)
        assertEquals(fixture.stateBeforeStart, fixture.currentState())
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(fixture.playerId))
    }

    /** 玩家所在桌子的階段。 */
    private enum class VenueKind {
        /** 進行中的對局。 */
        GAME,

        /** 等待室。 */
        ROOM,
    }

    /**
     * 玩家已入座 [kind] 的麻將桌，以及只接上認領路徑所需依賴的房間服務。
     *
     * @property testScope 執行互動工作的測試範圍。
     * @property kind 桌子目前的階段。
     * @param admittedChecks 前幾次詢問准許遊戲推進，之後都不准許。
     */
    private class Fixture(private val testScope: TestScope, private val kind: VenueKind, admittedChecks: Int = Int.MAX_VALUE) {
        /** 房間服務詢問是否准許遊戲推進的次數。 */
        var admissionChecks: Int = 0
            private set

        /** 右鍵桌子的玩家。 */
        val playerId: Uuid = Uuid.random()

        /** 玩家所在的桌子。 */
        private val tableState = MahjongTableControllerState {}

        /** 桌子的識別碼。 */
        val tableId: Uuid = tableState.tableId

        /** 玩家歸屬。 */
        val memberships = PlayerMembershipRepositoryImpl()

        /** 玩家依序收到的回覆。 */
        val feedback = mutableListOf<MinecraftPlayerFeedback>()

        /** 權威狀態。 */
        private val store = AuthoritativeStateStore()

        /** 與玩家同桌的另一位玩家。 */
        private val otherPlayerId: Uuid = Uuid.random()

        /** 房間服務認領桌子之前要做的變更。 */
        var beforeClaim: suspend () -> Unit = {}

        /** 受測的房間服務。 */
        private val service = MahjongTableRoomService(
            scope = TestAppScope(testScope),
            persistence = allocate(),
            authority = testServerSessionAuthority(
                store = store,
                memberships = object : PlayerMembershipRepository by memberships {
                    override suspend fun claimIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): MembershipClaimResult {
                        beforeClaim()
                        return memberships.claimIf(playerId, venueId, isStillValid)
                    }
                },
            ),
            selectableRules = allocate(),
            createRoom = allocate(),
            joinRoom = allocate(),
            leaveRoom = allocate(),
            toggleReady = allocate(),
            startGame = allocate(),
            addAiPlayer = allocate(),
            changeAiStrategy = allocate(),
            kickPlayer = allocate(),
            updateConfig = allocate(),
            feedbackPublisher = object : MinecraftPlayerFeedbackPublisher {
                override fun publish(playerId: Uuid, feedback: MinecraftPlayerFeedback) {
                    this@Fixture.feedback += feedback
                }
            },
            tableLocationRegistry = TableLocationRegistry(),
            reachableTableResolver = allocate(),
            memberCandidateResolver = allocate(),
            advanceManager = allocate(),
            serverHolder = ServerHolder(),
            tableStateDelivery = allocate(),
            dispatchers = TestDispatchers(testScope),
            json = allocate(),
            networkRegistries = unused(),
            dataStatus = MahjongDataStatus(),
            presentations = unused(),
            configChanger = allocate(),
            moduleRegistry = MahjongModuleRegistryImpl(),
            seatedParticipants = allocate(),
            allowParticipant = allocate(),
            actionContextResolver = allocate(),
            occupancyReplies = allocate(),
            gameplayAdmission = object : GameplayAdmission {
                override fun isOpen(): Boolean = ++admissionChecks <= admittedChecks

                override suspend fun awaitOpen() = error("The room service never waits for admission")
            },
            tableLayoutFit = TableLayoutFitChecker(moduleRegistry = unused(), tileLayoutProfiles = unused()),
            matchSeedSource = unused(),
        )

        /**
         * 寫入玩家已入座的權威狀態，讓玩家要求開局並執行完排入的工作。
         *
         * @param expectedRoom 從寫入的房間得出開局指定的房間狀態。
         */
        suspend fun start(expectedRoom: (Room) -> Room) {
            seat()
            memberships.claim(playerId, tableId)
            val room = checkNotNull(store.snapshot().rooms[tableId])
            seatedRoom = room
            service.start(player = WorldRuntimeTestSupport.player(playerId), expectedRoom = expectedRoom(room))
            testScope.advanceUntilIdle()
        }

        /** 玩家在對局中的桌子要求開局：沒有房間可以複核席位，開局前只剩遊戲推進的檢查。 */
        suspend fun startWithoutRoom() {
            seat()
            memberships.claim(playerId, tableId)
            stateBeforeStart = store.snapshot()
            service.start(player = WorldRuntimeTestSupport.player(playerId))
            testScope.advanceUntilIdle()
        }

        /** [startWithoutRoom] 要求開局之前的權威狀態。 */
        var stateBeforeStart: AuthoritativeStateSnapshot? = null
            private set

        /** @return 目前的權威狀態。 */
        suspend fun currentState(): AuthoritativeStateSnapshot = store.snapshot()

        /** [start] 寫入的房間。 */
        var seatedRoom: Room? = null
            private set

        /** @return 桌子目前的房間。 */
        suspend fun currentRoom(): Room? = store.snapshot().rooms[tableId]

        /** 寫入玩家已入座的權威狀態，讓玩家右鍵桌子並執行完排入的工作。 */
        suspend fun interact() {
            seat()
            val table = LocatedMahjongTable(
                blockEntity = allocate<ChestBlockEntity>(),
                controller = object : MahjongTableController {
                    override val mahjongTableState = tableState
                    override val mahjongTableFacing = MahjongTableFacing.NORTH
                },
            )
            service.interact(table, WorldRuntimeTestSupport.player(playerId))
            testScope.advanceUntilIdle()
        }

        /** 寫入玩家已入座 [kind] 的權威狀態。 */
        private suspend fun seat() {
            val players = listOf(playerId, otherPlayerId)
            store.load(
                state = when (kind) {
                    VenueKind.GAME -> AuthoritativeStateSnapshot(
                        games = mapOf(
                            pair = tableId to Game(
                                tableState = FakeTableStateFactory.create(id = tableId, players = players.map { FakeMahjongPlayerFactory.create(id = it) }),
                                flowConfig = GameFlowConfig(),
                            ),
                        ),
                    )
                    VenueKind.ROOM -> AuthoritativeStateSnapshot(
                        rooms = mapOf(tableId to Room(tableId, players.last(), GameConfig(FakeMahjongRuleConfig()), players)),
                    )
                },
            )
        }

        /** 把玩家移出桌子：對局已結束、房間只剩另一位玩家。 */
        suspend fun removePlayer() {
            store.load(
                state = when (kind) {
                    VenueKind.GAME -> AuthoritativeStateSnapshot()
                    VenueKind.ROOM -> AuthoritativeStateSnapshot(
                        rooms = mapOf(tableId to Room(tableId, otherPlayerId, GameConfig(FakeMahjongRuleConfig()), listOf(otherPlayerId))),
                    )
                },
            )
        }
    }

    /**
     * 以測試排程執行工作的應用作用域。
     *
     * @param testScope 提供測試排程的範圍。
     */
    private class TestAppScope(testScope: TestScope) : AppCoroutineScope {
        override val coroutineContext: CoroutineContext = SupervisorJob() + StandardTestDispatcher(testScope.testScheduler)

        override fun cancel() = coroutineContext.cancel()

        override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
            coroutineContext.cancel()
            return true
        }
    }

    /**
     * 每一種調度都使用測試排程。
     *
     * @param testScope 提供測試排程的範圍。
     */
    private class TestDispatchers(testScope: TestScope) : CoroutineDispatchers {
        override val main: CoroutineDispatcher = StandardTestDispatcher(testScope.testScheduler)
        override val default: CoroutineDispatcher = main
        override val io: CoroutineDispatcher = main
        override val aiDecision: CoroutineDispatcher = main
        override val aiDecisionParallelism: Int = 1
    }

    private companion object {
        /** 配置一個不執行建構子的物件，給認領路徑不會用到的依賴。 */
        inline fun <reified T> allocate(): T = WorldRuntimeTestSupport.allocate(T::class.java)

        /** 建立一個呼叫任何方法都會失敗的介面實作，給認領路徑不會用到的依賴。 */
        inline fun <reified T> unused(): T = T::class.java.cast(
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> error("${method.name} is not used") },
        )
    }
}
