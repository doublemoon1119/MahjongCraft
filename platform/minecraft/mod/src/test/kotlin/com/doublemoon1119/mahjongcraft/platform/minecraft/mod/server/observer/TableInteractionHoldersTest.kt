@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceKey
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證麻將桌互動記錄在連線、距離、維度與桌子來源改變時的有效性，以及移除通知只取走被移除來源的記錄。 */
class TableInteractionHoldersTest {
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

    /** 受測的互動記錄。 */
    private val holders = TableInteractionHolders(serverHolder, connections, delivery)

    /** 測試桌。 */
    private val tableId = Uuid.random()

    /** 測試桌的位置條目。控制點在 ([tableId] 的雜湊, 64, 0)。 */
    private val entry = environment.addTable(tableId)

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 查玩家目前的連線時會宣告頻道；這些測試不收送封包，只接受宣告。 */
    @BeforeTest
    fun installPacketTransport() {
        ModPackets.install(DeclaringOnlyPacketTransport)
    }

    @Test
    fun `a nearby player on the current connection is interacting`() {
        val connection = join(playerId, distance = 3.0)

        holders.record(connection, ticket())

        assertTrue(holders.isInteracting(tableId, playerId))
        assertEquals(mapOf(tableId to setOf(playerId)), holders.interactingObserversById())
    }

    @Test
    fun `walking out of range ends the interaction`() {
        val connection = join(playerId, distance = 3.0)
        holders.record(connection, ticket())

        moveTo(connection.listener.player, distance = 9.0)

        assertFalse(holders.isInteracting(tableId, playerId))
        assertEquals(emptyMap(), holders.interactingObserversById())
    }

    @Test
    fun `another dimension ends the interaction`() {
        val connection = join(playerId, distance = 3.0, dimension = Level.NETHER)

        holders.record(connection, ticket())

        assertFalse(holders.isInteracting(tableId, playerId))
    }

    @Test
    fun `a replaced connection ends the interaction`() {
        val old = join(playerId, distance = 3.0)
        holders.record(old, ticket())

        join(playerId, distance = 3.0)

        assertFalse(holders.isInteracting(tableId, playerId))
        assertEquals(emptyMap(), holders.interactingObserversById())
    }

    @Test
    fun `a newer click replaces the older record`() {
        val connection = join(playerId, distance = 3.0)
        val older = holders.record(connection, ticket())

        val newer = holders.record(connection, ticket())

        assertFalse(holders.isCurrent(older))
        assertTrue(holders.isCurrent(newer))
    }

    @Test
    fun `a removed source is no longer interacting but removal still takes its nearby holders`() {
        val connection = join(playerId, distance = 3.0)
        val removed = ticket()
        holders.record(connection, removed)
        environment.locations.clear()
        environment.addTable(tableId)

        assertFalse(holders.isInteracting(tableId, playerId))
        assertEquals(emptyMap(), holders.interactingObserversById())
        assertEquals(setOf(connection), holders.takeConnectionsHolding(removed))
        assertEquals(emptySet(), holders.takeConnectionsHolding(removed))
    }

    @Test
    fun `removal takes only holders of the removed source and skips distant ones`() {
        val near = join(playerId, distance = 3.0)
        val farId = Uuid.random()
        val far = join(farId, distance = 20.0)
        val removed = ticket()
        holders.record(near, removed)
        holders.record(far, removed)
        environment.locations.clear()
        val replacement = environment.addTable(tableId)
        val otherId = Uuid.random()
        val other = join(otherId, distance = 3.0)
        holders.record(other, ticketFor(replacement.tableId))

        assertEquals(setOf(near), holders.takeConnectionsHolding(removed))
        assertTrue(holders.isInteracting(tableId, otherId))
    }

    @Test
    fun `no running server means no interaction`() {
        val connection = join(playerId, distance = 3.0)
        holders.record(connection, ticket())

        serverHolder.clear()

        assertFalse(holders.isInteracting(tableId, playerId))
        assertEquals(emptyMap(), holders.interactingObserversById())
    }

    @Test
    fun `clearing drops every record`() {
        val connection = join(playerId, distance = 3.0)
        val removed = ticket()
        holders.record(connection, removed)

        holders.clear()

        assertFalse(holders.isInteracting(tableId, playerId))
        assertEquals(emptySet(), holders.takeConnectionsHolding(removed))
    }

    /** 目前測試桌的票據。 */
    private fun ticket(): TableStateTicket = ticketFor(tableId)

    /** 指定桌子目前的票據。 */
    private fun ticketFor(id: Uuid): TableStateTicket = delivery.capture(id) ?: error("table ticket missing")

    /**
     * 讓玩家以新連線加入，站在控制點東邊 [distance] 格處。
     *
     * @param id 玩家。
     * @param distance 與控制點中心的水平距離。
     * @param dimension 玩家所在的維度。
     * @return 登記成目前連線的新連線。
     */
    private fun join(id: Uuid, distance: Double, dimension: ResourceKey<Level> = Level.OVERWORLD): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        val level = WorldRuntimeTestSupport.level(server)
        WorldRuntimeTestSupport.put(level, Level::class.java, "dimension", dimension)
        WorldRuntimeTestSupport.put(player, Entity::class.java, "level", level)
        moveTo(player, distance)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, id).also(connections::connect)
    }

    /** 把玩家移到控制點中心東邊 [distance] 格處。 */
    private fun moveTo(player: ServerPlayer, distance: Double) {
        val location = entry.location
        WorldRuntimeTestSupport.put(player, Entity::class.java, "position", Vec3(location.x + 0.5 + distance, location.y + 0.5, location.z + 0.5))
    }

    /** 在呼叫端直接執行的排程器；這些測試不排程工作。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }
}

/** 只接受頻道宣告的封包收送方式。 */
private object DeclaringOnlyPacketTransport : PacketTransport {
    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

    /**
     * 這個測試替身不支援送出伺服器封包，呼叫時立即丟錯。
     *
     * @param player 收件玩家。
     * @param channelId 頻道識別碼。
     * @param buf 封包內容。
     */
    private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf): Nothing = error("Not used in these tests")

    override fun registerServerReceiver(
        channelId: ResourceLocation,
        receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
    ) = error("Not used in these tests")
}
