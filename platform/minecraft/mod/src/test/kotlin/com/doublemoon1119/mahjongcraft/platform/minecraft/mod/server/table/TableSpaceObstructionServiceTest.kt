@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceCellDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceObstructionDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證擺牌層標示以產生它的位置條目送出，而清除在位置條目被取代後仍送達玩家目前的連線。 */
class TableSpaceObstructionServiceTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 受測的服務。 */
    private val service = TableSpaceObstructionService(
        store = AuthoritativeStateStore(),
        locations = environment.locations,
        delivery = delivery,
        connections = connections,
        json = bundledNetworkJson(),
    )

    /** 測試桌。 */
    private val tableId = Uuid.random()

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    @Test
    fun `a marker from the current entry is sent and recorded for removal`() {
        val entry = environment.addTable(tableId)
        val connection = join()

        service.deliver(::findPlayer, listOf(TableSpaceObstructionDelivery(playerId, blocked(), entry)))

        assertEquals(listOf(connection.listener.player), transport.sent)
        assertEquals(setOf(connection), delivery.takeRecordedRecipients(ticketFor(entry)))
    }

    @Test
    fun `after the entry is replaced the old clear still arrives but an old marker does not`() {
        val old = environment.addTable(tableId)
        val connection = join()
        environment.locations.clear()
        val replacement = environment.addTable(tableId)

        service.deliver(
            findPlayer = ::findPlayer,
            deliveries = listOf(
                TableSpaceObstructionDelivery(playerId, blocked(), old),
                TableSpaceObstructionDelivery(playerId, cleared(), old),
                TableSpaceObstructionDelivery(playerId, blocked(), replacement),
            ),
        )

        assertEquals(listOf(cleared(), blocked()), transport.payloads)
        assertEquals(List(2) { connection.listener.player }, transport.sent)
    }

    @Test
    fun `nothing is sent to a replaced connection`() {
        val entry = environment.addTable(tableId)
        val old = join()
        join()

        service.deliver(
            findPlayer = { old.listener.player },
            deliveries = listOf(TableSpaceObstructionDelivery(playerId, cleared(), entry), TableSpaceObstructionDelivery(playerId, blocked(), entry)),
        )

        assertTrue(transport.sent.isEmpty())
    }

    /** 讓玩家以新的連線加入，取代先前的連線。 */
    private fun join(): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(playerId, server)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, playerId).also(connections::connect)
    }

    /** 依 UUID 找玩家目前連線上的玩家。 */
    private fun findPlayer(id: Uuid): ServerPlayer? = connections.current(id)?.listener?.player

    /** 指定位置條目的票據。 */
    private fun ticketFor(entry: TableLocationEntry): TableStateTicket = delivery.ticketFor(entry) ?: error("table ticket missing")

    /** 擋住一格的標示。 */
    private fun blocked(): TableSpaceObstructionPayloadDto = cleared().copy(cells = listOf(TableSpaceCellDto(0, 65, 0)))

    /** 清除標示。 */
    private fun cleared(): TableSpaceObstructionPayloadDto = TableSpaceObstructionPayloadDto(tableId = tableId.toString(), dimensionId = "minecraft:overworld", cells = emptyList())

    /** 在呼叫端直接執行的排程器；這些測試不排程工作。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /** 記錄送給玩家的擺牌層標示。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家。 */
        val sent = mutableListOf<ServerPlayer>()

        /** 依送出順序記錄的標示。 */
        val payloads = mutableListOf<TableSpaceObstructionPayloadDto>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += player
            payloads += bundledNetworkJson().decodeFromString(TableSpaceObstructionPayloadDto.serializer(), buf.readUtf())
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }
}
