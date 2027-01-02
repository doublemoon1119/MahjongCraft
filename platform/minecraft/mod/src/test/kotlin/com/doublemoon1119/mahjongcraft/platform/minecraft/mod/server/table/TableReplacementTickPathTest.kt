@file:OptIn(ExperimentalCoroutinesApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScopeImpl
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverRole
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ObserverResultPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ResultRetentionListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderLogs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverResultPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverViewPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.PlayerIdentitySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverViewReplicationService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.BroadcastTableRemovalNotifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableSpaceObstructionService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledNetworkDtos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.level.Level
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 只以伺服器 tick 驅動同步與擺牌層檢查，確認同一個 ID 換上新桌時，舊桌的移除、重試與新桌的視圖、標示依序送達。
 *
 * 通知者自己的交付工作在登記失效後立即取消，之後只有 tick 觸發的同步會重試。送出端、位置登記表、收件記錄與擺牌層檢查都是正式
 * 實作；只有視圖內容（一律為空桌）與擺牌層的格子由測試決定。
 */
class TableReplacementTickPathTest {
    /** 一個收件者的移除先失敗、跨多次檢查後才重試成功：沒送到的只記錄連線收到移除，新桌的視圖與標示排在最後一次移除之後。 */
    @Test
    fun `a removal retried by ticks reaches its unsent recipient before the replacement's view and marker`() = runTest {
        val fixture = Fixture(this)
        val member = fixture.join()
        val recordedOnly = fixture.join()
        val replacementOnly = fixture.join()
        val oldEntry = fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.blocked = true
        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(listOf("view:Vacant", fixture.markerOf(oldEntry)), fixture.kinds(member))
        assertTrue(fixture.delivery.sendRecorded(fixture.ticket(), recordedOnly) {})

        fixture.commitRemoval(captured = setOf(member), failingRecipient = recordedOnly)
        val replacementEntry = fixture.environment.addTable(fixture.tableId)
        assertEquals(oldEntry, replacementEntry)
        assertNotSame(oldEntry, replacementEntry)
        fixture.putRoom(member)
        assertTrue(fixture.delivery.sendRecorded(fixture.ticket(), replacementOnly) {})
        fixture.tick(times = SCAN_INTERVAL * 2)

        assertEquals(emptyList(), fixture.kinds(recordedOnly), "The failing recipient has received nothing yet")
        val whileFailing = fixture.kinds(member).drop(2)
        assertTrue(whileFailing.isNotEmpty() && whileFailing.all { it == REMOVED }, "Only retried removals reach the member while it fails: $whileFailing")
        assertTrue(fixture.delivery.hasCommittedRemoval(fixture.tableId))

        fixture.transport.failingRemovals.clear()
        fixture.tick(times = SCAN_INTERVAL)

        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly))
        assertEquals(emptyList(), fixture.kinds(replacementOnly), "The replacement's own recipient waits for its own removal")
        val memberKinds = fixture.kinds(member)
        assertEquals(listOf("view:Vacant", fixture.markerOf(replacementEntry)), memberKinds.drop(memberKinds.lastIndexOf(REMOVED) + 1))
        assertFalse(memberKinds.any { it == CLEAR }, "No marker clear is sent for the removed table: $memberKinds")

        val settled = memberKinds.size
        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(settled, fixture.kinds(member).size, "An unchanged scan sends nothing more")

        fixture.commitRemoval(captured = emptySet(), failingRecipient = null)
        fixture.tick()
        assertEquals(listOf(REMOVED), fixture.kinds(replacementOnly), "The replacement's own removal reaches its recorded recipient")
    }

    /**
     * 送出端排入移除後、同步記下結果前被取消：下一輪再送一次移除給追蹤的成員，內容相同的新桌視圖仍重新送出。只記錄的連線在
     * 被取消的那一輪已排入移除，不再重送。
     */
    @Test
    fun `a round cancelled after the removal is queued sends it again before the equal replacement view`() = runTest {
        val fixture = Fixture(this)
        val member = fixture.join()
        val recordedOnly = fixture.join()
        fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.tick()
        assertEquals(listOf("view:Vacant"), fixture.kinds(member))
        assertTrue(fixture.delivery.sendRecorded(fixture.ticket(), recordedOnly) {})

        fixture.commitRemoval(captured = setOf(member), failingRecipient = null)
        fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.sender.cancelAfterNextRemoval = true
        fixture.tick()
        assertEquals(listOf("view:Vacant", REMOVED), fixture.kinds(member))
        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly), "The recorded-only connection receives the removal before the cancellation")
        assertTrue(fixture.delivery.hasCommittedRemoval(fixture.tableId), "The cancelled round leaves the removal committed")

        fixture.tick(times = 2)

        assertEquals(listOf("view:Vacant", REMOVED, REMOVED, "view:Vacant"), fixture.kinds(member))
        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly), "The recorded-only connection already has its queued removal and is not sent another")
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))
    }

    /** 送出移除到一半被取消：還沒收到的只記錄連線在下一輪收到移除，新桌視圖排在成員最後一次移除之後。 */
    @Test
    fun `a round cancelled partway through the recipients still reaches the recorded-only connection`() = runTest {
        val fixture = Fixture(this)
        val member = fixture.join()
        val recordedOnly = fixture.join()
        fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.tick()
        assertTrue(fixture.delivery.sendRecorded(fixture.ticket(), recordedOnly) {})

        fixture.commitRemoval(captured = setOf(member), failingRecipient = null)
        fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.transport.cancelAfterRemovalTo = member.listener.player
        fixture.tick()
        assertEquals(listOf("view:Vacant", REMOVED), fixture.kinds(member), "The captured member is sent first and the round is cancelled after it")
        assertEquals(emptyList(), fixture.kinds(recordedOnly), "The recorded-only connection is not reached in the cancelled round")
        assertTrue(fixture.delivery.hasCommittedRemoval(fixture.tableId), "The cancelled round leaves the removal committed")

        fixture.tick(times = 2)

        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly), "The retry reaches the restored recorded-only connection once")
        assertEquals(listOf("view:Vacant", REMOVED, REMOVED, "view:Vacant"), fixture.kinds(member))
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))
    }

    /**
     * 新桌 B 在 A 的移除送出前也被移除，再換上 C：送出的是 B 的移除，只被 B 捕捉的連線收到；A 只記錄的連線也經這次移除收到。
     * 成員只收到一次移除，C 的不同格子標示排在它之後。
     */
    @Test
    fun `a superseding removal keeps the older recorded-only connection while the next table waits`() = runTest {
        val fixture = Fixture(this)
        val member = fixture.join()
        val recordedOnly = fixture.join()
        val secondOnly = fixture.join()
        val oldEntry = fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.blocked = true
        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(listOf("view:Vacant", fixture.markerOf(oldEntry)), fixture.kinds(member))
        assertTrue(fixture.delivery.sendRecorded(fixture.ticket(), recordedOnly) {})

        fixture.commitRemoval(captured = setOf(member), failingRecipient = null)
        fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.commitRemoval(captured = setOf(member, secondOnly), failingRecipient = null)
        val thirdEntry = fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.blockedHeight = 2
        fixture.tick(times = SCAN_INTERVAL)

        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly), "The first table's recorded-only connection gets one removal")
        assertEquals(listOf(REMOVED), fixture.kinds(secondOnly), "The superseding removal is the one delivered")
        val memberKinds = fixture.kinds(member)
        assertEquals(listOf("view:Vacant", fixture.markerOf(oldEntry), REMOVED, "view:Vacant", fixture.markerOf(thirdEntry, height = 2)), memberKinds)
        assertFalse(fixture.delivery.hasCommittedRemoval(fixture.tableId))

        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(memberKinds, fixture.kinds(member), "An unchanged scan sends nothing more")
        assertEquals(listOf(REMOVED), fixture.kinds(recordedOnly))
    }

    /** 標示送給一位收件者失敗時，同桌另一位與另一張桌子照常收到；內容不變的下一次檢查只重送失敗的那一位。 */
    @Test
    fun `a failing marker recipient is retried on the next unchanged scan without affecting the others`() = runTest {
        val fixture = Fixture(this)
        val failing = fixture.join()
        val sameTable = fixture.join()
        val otherTable = fixture.join()
        val entry = fixture.environment.addTable(fixture.tableId)
        val otherTableId = Uuid.random()
        val otherEntry = fixture.environment.addTable(otherTableId)
        fixture.putRoom(failing, sameTable)
        fixture.putRoom(otherTable, tableId = otherTableId)
        fixture.blocked = true
        fixture.transport.failingMarkers += failing.listener.player

        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(emptyList(), fixture.markers(failing))
        assertEquals(listOf(fixture.markerOf(entry)), fixture.markers(sameTable))
        assertEquals(listOf(fixture.markerOf(otherEntry)), fixture.markers(otherTable))

        fixture.transport.failingMarkers.clear()
        fixture.tick(times = SCAN_INTERVAL)

        assertEquals(listOf(fixture.markerOf(entry)), fixture.markers(failing))
        assertEquals(listOf(fixture.markerOf(entry)), fixture.markers(sameTable))
        assertEquals(listOf(fixture.markerOf(otherEntry)), fixture.markers(otherTable))
    }

    /** 開始清理期間標示被拒送；清理取消後，內容不變的下一次檢查照常送出。 */
    @Test
    fun `a marker refused while the cleanup has begun is sent on the next unchanged scan after it is cancelled`() = runTest {
        val fixture = Fixture(this)
        val member = fixture.join()
        val entry = fixture.environment.addTable(fixture.tableId)
        fixture.putRoom(member)
        fixture.blocked = true
        val ticket = fixture.ticket()
        assertTrue(fixture.delivery.beginRemoval(ticket))

        fixture.tick(times = SCAN_INTERVAL)
        assertEquals(emptyList(), fixture.markers(member))

        fixture.delivery.finishRemoval(ticket)
        fixture.tick(times = SCAN_INTERVAL)

        assertEquals(listOf(fixture.markerOf(entry)), fixture.markers(member))
    }

    /**
     * 以正式元件組成、只靠 tick 驅動的伺服器同步。
     *
     * @property testScope 控制主執行緒排程的測試作用域。
     */
    private class Fixture(private val testScope: TestScope) {
        /** 主執行緒排程。 */
        val dispatchers = TestDispatchers(testScope)

        /** 伺服器。 */
        val server: MinecraftServer = WorldRuntimeTestSupport.server()

        /** 目前的伺服器。 */
        val serverHolder = ServerHolder().apply { set(server) }

        /** 記錄並解碼送給玩家的封包。 */
        val transport = DecodingTransport().also(ModPackets::install)

        /** 測試桌。 */
        val tableId = Uuid.random()

        /** 使用正式位置登記表的桌子環境。 */
        val environment = FakeTableStateDeliveryEnvironment(TableLocationRegistry())

        /** 玩家目前的連線。 */
        val connections = ObserverConnectionRegistry()

        /** 桌子來源、收件記錄與移除標記。 */
        val delivery = TableStateDelivery(dispatchers, environment, connections)

        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 線路序列化設定。 */
        private val json = bundledNetworkJson()

        /** 手牌排列的交付。 */
        val handOrders = HandOrderDelivery(HandOrderLogs(), store, delivery, connections, serverHolder, json)

        /** 送出視圖與移除的正式送出端，可在移除排入後模擬取消。 */
        val sender = CancellableSender(
            delegate = ObserverViewPacketSender(
                serverHolder = serverHolder,
                tableStateDelivery = delivery,
                analysisDtoMapper = ReadinessAnalysisDtoMapper(),
                playerIdentities = PlayerIdentitySender(ServerPlayerIdentityStore(serverHolder), serverHolder, dispatchers, json),
                characterSnapshots = NoCharacters,
                json = json,
                networkRegistries = DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos),
                handOrders = handOrders,
                simulationTicks = WorldSimulationTicks(),
            ),
        )

        /** 只有房間成員看得到桌子的受眾。 */
        private val audience = MemberAudience()

        /** 視圖同步。看得到的桌子一律投影成空桌。 */
        val replicator = ObserverViewReplicator(
            store = store,
            projector = { _, _, _, role -> if (role == ObserverRole.NONE) ObserverView.HIDDEN else ObserverView(base = ObserverBase.Vacant, automaticControl = null) },
            decisionProjector = promptlessDecisionProjector(),
            timerSource = NoTimerSampleSource(),
            clock = ZeroMonotonicClock,
            audience = audience,
            sender = sender,
        )

        /** 剛直接操作過麻將桌的玩家。 */
        private val holders = TableInteractionHolders(serverHolder, connections, delivery)

        /** 通知者的工作作用域。登記失效後立即取消，交付只靠 tick。 */
        private val notifierScope = AppCoroutineScopeImpl(dispatchers)

        /** 桌子移除的通知者。 */
        val notifier = BroadcastTableRemovalNotifier(
            delivery = delivery,
            environment = environment,
            replicator = replicator,
            connections = connections,
            holders = holders,
            scope = notifierScope,
            dispatchers = dispatchers,
            handOrders = handOrders,
        )

        /** 記錄 tick 監聽器的伺服器事件。 */
        private val events = RecordingServerEvents()

        /** 擺牌層是否擋住。擋住時每張桌子擋住控制方塊正上方 [blockedHeight] 格的那一格。 */
        var blocked = false

        /** 擋住的格子在控制方塊上方幾格。 */
        var blockedHeight = 1

        init {
            WorldRuntimeTestSupport.put(server, MinecraftServer::class.java, "levels", mapOf(Level.OVERWORLD to WorldRuntimeTestSupport.level(server)))
            val names = ResultNameDescriptors { null }
            val resultSender = ObserverResultPacketSender(serverHolder, delivery, names, json, ExtensionFailurePolicy.Default)
            val results = ObserverResultDelivery(store, audience, resultSender, invalidations = replicator, listener = ResultRetentionListener(names))
            ObserverViewReplicationService(
                scope = SessionBackgroundScope(dispatchers).apply { startSession() },
                dispatchers = dispatchers,
                replicator = replicator,
                connections = connections,
                holders = holders,
                delivery = delivery,
                results = results,
                store = store,
                publication = ObserverResultPublication(
                    store = store,
                    delivery = results,
                    names = names,
                    tableStateDelivery = delivery,
                    moduleRegistry = MahjongModuleRegistryImpl(),
                    serverHolder = serverHolder,
                    failurePolicy = ExtensionFailurePolicy.Default,
                ),
                resultSender = resultSender,
                resultNames = names,
                handOrders = handOrders,
            ).registerEvents(events)
            TableSpaceObstructionService(
                store = store,
                locations = environment.locations,
                delivery = delivery,
                connections = connections,
                json = json,
                scanner = { _, controller -> if (blocked) listOf(controller.above(blockedHeight)) else emptyList() },
            ).apply {
                registerEvents(events)
                startSession(server)
            }
        }

        /** 讓一位新玩家連線並要求初始化。 */
        fun join(): MinecraftObserverConnection {
            val id = Uuid.random()
            val player = WorldRuntimeTestSupport.player(id, server)
            val connection = MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, server), id)
            connections.connect(connection)
            replicator.requestInitialization(connection)
            return connection
        }

        /** 目前測試桌的來源票據。 */
        fun ticket(): TableStateTicket = delivery.capture(tableId) ?: error("table ticket missing")

        /**
         * 以這些玩家組成的等待房間取代桌子的內容。
         *
         * @param members 房間的真人成員，第一位是房主。
         * @param tableId 桌子。
         */
        suspend fun putRoom(vararg members: MinecraftObserverConnection, tableId: Uuid = this.tableId) = store.update { state ->
            val ids = members.map { it.observerId }
            val room = Room(id = tableId, hostId = ids.first(), gameConfig = GameConfig(RiichiRuleConfig()), playerIds = ids)
            AuthoritativeStateUpdate(state = state.copy(rooms = state.rooms + (tableId to room)), result = Unit)
        }

        /**
         * 以清理成功的順序移除測試桌：捕捉通知、開始清理、刪除位置與房間、確定移除並登記失效，之後停止通知者的交付工作。
         *
         * @param captured 清理前追蹤這張桌子的玩家。
         * @param failingRecipient 送出移除時一律失敗的收件者，直到測試清除。
         */
        suspend fun commitRemoval(captured: Set<MinecraftObserverConnection>, failingRecipient: MinecraftObserverConnection?) {
            environment.trackingObserverIds = captured.mapTo(mutableSetOf()) { it.observerId }
            val notification = notifier.capture(tableId) ?: error("notification missing")
            assertTrue(notifier.beginRemoval(notification))
            environment.removeTable(tableId)
            store.update { state -> AuthoritativeStateUpdate(state = state.copy(rooms = state.rooms - tableId), result = Unit) }
            failingRecipient?.let { transport.failingRemovals += it.listener.player }
            notifier.completeRemoval(notification, removedPlayerIds = emptySet())
            notifierScope.cancel()
            environment.trackingObserverIds = emptySet()
        }

        /**
         * 觸發伺服器 tick 結束事件，每次都讓主執行緒跑完排入的工作。
         *
         * @param times 次數。
         */
        fun tick(times: Int = 1) = repeat(times) {
            events.fire("tickEnd", server)
            testScope.runCurrent()
        }

        /** 依送出順序，[connection] 收到的測試桌封包種類。 */
        fun kinds(connection: MinecraftObserverConnection): List<String> = transport.received.filter { it.player === connection.listener.player && it.tableId == tableId.toString() }.map { it.kind }

        /** 依送出順序，[connection] 收到的擺牌層標示。 */
        fun markers(connection: MinecraftObserverConnection): List<String> = transport.received.filter { it.player === connection.listener.player && it.kind.startsWith(MARKER) }.map { it.kind }

        /**
         * [entry] 的桌子被擋住時送出的標示種類。
         *
         * @param entry 桌子的位置條目。
         * @param height 擋住的格子在控制方塊上方幾格。
         */
        fun markerOf(entry: TableLocationEntry, height: Int = 1): String = with(entry.location) { "$MARKER$x,${y + height},$z" }

        /** 只有房間成員看得到桌子的受眾。 */
        private inner class MemberAudience : ObserverAudienceSource {
            override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

            override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = false

            override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

            override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = false

            override fun currentConnection(observerId: Uuid): ObserverConnection? = connections.current(observerId)
        }
    }

    /**
     * 轉交正式送出端，可在一次移除排入並回報成功之後丟出取消。
     *
     * @property delegate 正式送出端。
     */
    private class CancellableSender(private val delegate: ObserverViewPacketSender) : ObserverViewSender by delegate {
        /** 下一次移除成功排入後丟出取消。 */
        var cancelAfterNextRemoval = false

        override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
            val delivered = delegate.invalidateVenue(connections, venueId, requestId)
            if (delivered && cancelAfterNextRemoval) {
                cancelAfterNextRemoval = false
                throw CancellationException("Cancelled after the removal was queued")
            }
            return delivered
        }
    }

    /** 不送任何角色資料的角色外觀交付。視圖一律為空桌，不會用到。 */
    private object NoCharacters : AiCharacterSnapshotDelivery {
        override fun sendAuthorized(player: ServerPlayer, tableId: Uuid, source: Any): Boolean = true

        override fun forget(player: ServerPlayer, tableId: Uuid) = Unit

        override fun forgetAll(player: ServerPlayer) = Unit
    }

    /**
     * 一份解碼後的封包。
     *
     * @property player 收件玩家。
     * @property tableId 所屬桌子的字串。不屬於桌子時為 null。
     * @property kind 封包種類：視圖為 `view:` 加內容種類，移除為 [REMOVED]，標示為 [MARKER] 加格子座標，清除為 [CLEAR]。
     */
    private class Received(val player: ServerPlayer, val tableId: String?, val kind: String)

    /** 解碼並記錄送給玩家的封包，可指定送出時失敗的收件者。 */
    private class DecodingTransport : PacketTransport {
        /** 依送出順序記錄的封包。 */
        val received = mutableListOf<Received>()

        /** 送出移除時丟出例外的玩家。 */
        val failingRemovals = mutableListOf<ServerPlayer>()

        /** 送出擺牌層標示時丟出例外的玩家。 */
        val failingMarkers = mutableListOf<ServerPlayer>()

        /** 下一次排入給這位玩家的移除記下後丟出取消。 */
        var cancelAfterRemovalTo: ServerPlayer? = null

        /** 線路序列化設定。 */
        private val json = bundledNetworkJson()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 解碼桌況與擺牌層標示封包，依測試設定模擬排入失敗，並記下收到的內容。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: Identifier, buf: FriendlyByteBuf) {
            val decoded = when (channelId) {
                MahjongChannels.observerView.channelId -> json.decodeFromString(ObserverViewPayloadDto.serializer(), buf.readUtf()).let { view ->
                    check(view.base != ObserverBaseDto.Removed || failingRemovals.none { it === player }) { "Removal enqueue failed" }
                    Received(player, view.venueId, if (view.base == ObserverBaseDto.Removed) REMOVED else "view:${view.base?.let { it::class.simpleName }}")
                }
                MahjongChannels.tableSpaceObstruction.channelId -> json.decodeFromString(TableSpaceObstructionPayloadDto.serializer(), buf.readUtf()).let { marker ->
                    check(marker.cells.isEmpty() || failingMarkers.none { it === player }) { "Marker enqueue failed" }
                    Received(player, marker.tableId, if (marker.cells.isEmpty()) CLEAR else MARKER + marker.cells.joinToString(";") { "${it.x},${it.y},${it.z}" })
                }
                else -> Received(player, tableId = null, kind = channelId.toString())
            }
            received += decoded
            if (decoded.kind == REMOVED && cancelAfterRemovalTo === player) {
                cancelAfterRemovalTo = null
                throw CancellationException("Cancelled after a removal was queued for one recipient")
            }
        }

        override fun registerServerReceiver(
            channelId: Identifier,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }

    /**
     * 主執行緒依測試排程執行、其餘立即執行的排程器。
     *
     * @param scope 提供共用排程器的測試作用域。
     */
    private class TestDispatchers(scope: TestScope) : CoroutineDispatchers {
        override val default: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val io: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val main: CoroutineDispatcher = StandardTestDispatcher(scope.testScheduler)
        override val aiDecision: CoroutineDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        override val aiDecisionParallelism: Int = 1
    }

    private companion object {
        /** 擺牌層兩次檢查之間的 tick 數。 */
        const val SCAN_INTERVAL = 10

        /** 移除的封包種類。 */
        const val REMOVED = "removed"

        /** 清除標示的封包種類。 */
        const val CLEAR = "clear"

        /** 有格子的標示的封包種類前綴。 */
        const val MARKER = "marker:"
    }
}
