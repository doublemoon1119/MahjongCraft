package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverRole
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RuleDecisionDefaults
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證開啟回覆排在同一份樣本的桌子視圖之後送出，帶著登記時的位置，並在不再需要時丟棄。 */
class TableOccupancyRepliesTest {
    /** 依送出順序記錄的事件：`view:Room`／`view:Vacant` 代表帶著該種內容的桌子視圖，`reply` 代表開啟回覆。 */
    private val events = mutableListOf<String>()

    /** 送出的占用回覆。 */
    private val occupancies = mutableListOf<TableOccupancyPayloadDto>()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 目前的伺服器。 */
    private val serverHolder = ServerHolder().apply { set(server) }

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 互動記錄。 */
    private val holders = TableInteractionHolders(serverHolder, connections, delivery)

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 受測的同步。可見範圍只有互動記錄；看得到的桌子有房間時投影成房間，沒有時投影成空桌。 */
    private val replicator = ObserverViewReplicator(
        store = store,
        projector = { venue, _, observerId, role ->
            when {
                role == ObserverRole.NONE -> ObserverView.HIDDEN
                venue is Room -> ObserverView(base = ObserverBase.Room(venue.toSnapshot(observerId)), automaticControl = null)
                else -> ObserverView(base = ObserverBase.Vacant, automaticControl = null)
            }
        },
        decisionProjector = promptlessDecisionProjector(),
        timerSource = NoTimerSampleSource(),
        clock = ZeroMonotonicClock,
        audience = HolderAudience(),
        sender = RecordingViewSender(),
    )

    /** 受測的占用回覆。 */
    private val replies = TableOccupancyReplies(
        replicator = replicator,
        connections = connections,
        holders = holders,
        delivery = delivery,
        serverHolder = serverHolder,
        json = bundledNetworkJson(),
        selectableRules = ServerSelectableRules(
            configState = MinecraftServerConfigState(),
            presentations = GameConfigPresentationRegistryImpl(RuleDecisionDefaults.NONE),
            moduleRegistry = MahjongModuleRegistryImpl(),
            defaultGameConfigProvider = { error("Replies do not create rooms") },
        ),
    )

    /** 測試桌。 */
    private val tableId = Uuid.random()

    /** 測試桌的位置條目。 */
    private val entry = environment.addTable(tableId)

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 安裝記錄占用回覆的封包收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(RecordingTransport())
    }

    @Test
    fun `a click is answered after the venue view with the room in the sample`() = runTest {
        putRoom(room())
        val player = join()

        replies.requestForClick(player, ticket())
        replicator.replicate()

        assertEquals(listOf("view:Room", "reply"), events)
        val reply = occupancies.single()
        assertEquals(tableId.toString(), reply.tableId)
        assertEquals(entry.location.dimensionId, reply.dimensionId)
        assertEquals(listOf(entry.location.x, entry.location.y, entry.location.z), listOf(reply.tableX, reply.tableY, reply.tableZ))
    }

    @Test
    fun `a click on an empty table is answered as vacant`() = runTest {
        val player = join()

        replies.requestForClick(player, ticket())
        replicator.replicate()

        assertEquals(listOf("view:Vacant", "reply"), events)
        assertEquals(tableId.toString(), occupancies.single().tableId)
    }

    @Test
    fun `repeated clicks are answered once`() = runTest {
        putRoom(room())
        val player = join()

        replies.requestForClick(player, ticket())
        replies.requestForClick(player, ticket())
        replicator.replicate()
        replicator.replicate()

        assertEquals(1, occupancies.size)
    }

    @Test
    fun `a click from a replaced connection is not answered`() = runTest {
        putRoom(room())
        val old = join()
        join()

        replies.requestForClick(old, ticket())
        replicator.replicate()

        assertEquals(emptyList(), occupancies)
    }

    @Test
    fun `a departure reply is dropped while the departed room is still there and sent once it is gone`() = runTest {
        val departed = room()
        putRoom(departed)
        val player = join()

        replies.requestAfterDeparture(player, ticket(), departedRoomInstanceId = departed.admission.instanceId)
        replicator.replicate()
        assertEquals(emptyList(), occupancies)

        putRoom(room())
        replies.requestAfterDeparture(player, ticket(), departedRoomInstanceId = departed.admission.instanceId)
        replicator.replicate()
        assertEquals(1, occupancies.size)
        assertEquals(listOf("view:Room", "view:Room", "reply"), events)
    }

    /** 目前測試桌的票據。 */
    private fun ticket(): TableStateTicket = delivery.capture(tableId) ?: error("table ticket missing")

    /** 以另一位玩家為房主的兩人房間。 */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = tableId, hostId = hostId, gameConfig = GameConfig(RiichiRuleConfig()), playerIds = listOf(hostId, playerId))
    }

    /** 以房間取代測試桌的內容。 */
    private suspend fun putRoom(room: Room) = store.update { state ->
        AuthoritativeStateUpdate(state = state.copy(rooms = state.rooms + (tableId to room), games = state.games - tableId), result = Unit)
    }

    /** 讓玩家以新連線加入並要求初始化，站在控制點旁邊。 */
    private fun join(): ServerPlayer {
        val player = WorldRuntimeTestSupport.player(playerId, server)
        val level = WorldRuntimeTestSupport.level(server)
        WorldRuntimeTestSupport.put(level, Level::class.java, "dimension", Level.OVERWORLD)
        WorldRuntimeTestSupport.put(player, Entity::class.java, "level", level)
        val location = entry.location
        WorldRuntimeTestSupport.put(player, Entity::class.java, "position", Vec3(location.x + 2.0, location.y.toDouble(), location.z.toDouble()))
        val listener = WorldRuntimeTestSupport.connect(player, server)
        val connection = MinecraftObserverConnection(listener, playerId)
        connections.connect(connection)
        replicator.requestInitialization(connection)
        return player
    }

    /** 可見範圍只有互動記錄的受眾。 */
    private inner class HolderAudience : ObserverAudienceSource {
        override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

        override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = false

        override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = holders.interactingObserversById()

        override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = holders.isInteracting(venueId, observerId)

        override fun currentConnection(observerId: Uuid): ObserverConnection? = connections.current(observerId)
    }

    /** 記錄桌子視圖送出順序的送出器。 */
    private inner class RecordingViewSender : ObserverViewSender {
        override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean = true

        override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean {
            if (update.includesBase) events += "view:${update.view.base::class.simpleName}"
            return true
        }

        override fun captureSource(venueId: Uuid): ObserverVenueSource = object : ObserverVenueSource {}

        override fun sendDecision(
            connection: ObserverConnection,
            venueId: Uuid,
            epoch: Long,
            decision: ObserverDecisionDelivery,
            source: ObserverVenueSource,
        ): Boolean = true

        override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean = true
    }

    /** 解出占用回覆並記錄的封包收送方式。 */
    private inner class RecordingTransport : PacketTransport {
        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 解碼桌位回覆並記下回覆內容與事件順序；其他頻道丟錯。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: Identifier, buf: FriendlyByteBuf) {
            check(channelId == MahjongChannels.tableOccupancy.channelId) { "Unexpected channel $channelId" }
            val reply = bundledNetworkJson().decodeFromString(TableOccupancyPayloadDto.serializer(), buf.readUtf())
            occupancies += reply
            events += "reply"
        }

        override fun registerServerReceiver(
            channelId: Identifier,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }
}
