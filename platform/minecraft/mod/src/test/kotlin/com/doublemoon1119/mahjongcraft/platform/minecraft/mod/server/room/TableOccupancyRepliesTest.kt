@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverRole
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/** 驗證占用回覆排在同一份樣本的桌子視圖之後送出，內容取自該樣本，並在不再需要時丟棄。 */
class TableOccupancyRepliesTest {
    /** 依送出順序記錄的事件：`view` 代表桌子視圖，其餘為占用回覆的占用種類。 */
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

    /** 受測的同步。可見範圍只有互動記錄；看得到的桌子一律投影成同一份視圖，只用來確認送出順序。 */
    private val replicator = ObserverViewReplicator(
        store = store,
        projector = { _, _, _, role -> if (role == ObserverRole.NONE) ObserverView.HIDDEN else ObserverView(base = ObserverBase.Vacant, automaticControl = null) },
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
        networkRegistries = DefaultNetworkDtoRegistries().apply { registerBundledNetworkDtos() },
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

        assertEquals(listOf("view", "ROOM"), events)
        val reply = occupancies.single()
        assertEquals(tableId.toString(), reply.tableId)
        assertEquals(entry.location.dimensionId, reply.dimensionId)
        assertEquals(listOf(entry.location.x, entry.location.y, entry.location.z), listOf(reply.tableX, reply.tableY, reply.tableZ))
    }

    @Test
    fun `a click on a playing table reports the roster and config of the sample`() = runTest {
        val aiId = Uuid.random()
        putGame(game(aiId))
        val player = join()

        replies.requestForClick(player, ticket())
        replicator.replicate()

        val reply = occupancies.single()
        assertEquals(TableOccupancyDto.GAME, reply.occupancy)
        assertEquals(listOf(playerId.toString(), aiId.toString()), reply.playingPlayerIds)
        assertEquals(listOf(aiId.toString()), reply.playingAiPlayerIds)
        assertNotNull(reply.playingGameConfig)
    }

    @Test
    fun `a click on an empty table is answered as vacant`() = runTest {
        val player = join()

        replies.requestForClick(player, ticket())
        replicator.replicate()

        assertEquals(listOf("view", "VACANT"), events)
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
        assertEquals(listOf(TableOccupancyDto.ROOM), occupancies.map { it.occupancy })
    }

    /** 目前測試桌的票據。 */
    private fun ticket(): TableStateTicket = delivery.capture(tableId) ?: error("table ticket missing")

    /** 以另一位玩家為房主的兩人房間。 */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = tableId, hostId = hostId, gameConfig = GameConfig(RiichiRuleConfig()), playerIds = listOf(hostId, playerId))
    }

    /** 玩家與一位 AI 的對局。 */
    private fun game(aiId: Uuid): Game = Game(
        tableState = FakeTableStateFactory.create(
            id = tableId,
            players = listOf(
                FakeMahjongPlayerFactory.create(seatWind = Wind.EAST, id = playerId),
                FakeMahjongPlayerFactory.create(seatWind = Wind.SOUTH, id = aiId),
            ),
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameConfig(RiichiRuleConfig()).flowConfig,
        hostId = playerId,
        aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
    )

    /** 以房間取代測試桌的內容。 */
    private suspend fun putRoom(room: Room) = store.update { state ->
        AuthoritativeStateUpdate(state = state.copy(rooms = state.rooms + (tableId to room), games = state.games - tableId), result = Unit)
    }

    /** 以對局取代測試桌的內容。 */
    private suspend fun putGame(game: Game) = store.update { state ->
        AuthoritativeStateUpdate(state = state.copy(rooms = state.rooms - tableId, games = state.games + (tableId to game)), result = Unit)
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
            events += "view"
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
        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            check(channelId == MahjongChannels.tableOccupancy.channelId) { "Unexpected channel $channelId" }
            val reply = bundledNetworkJson().decodeFromString(TableOccupancyPayloadDto.serializer(), buf.readUtf())
            occupancies += reply
            events += reply.occupancy.name
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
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
