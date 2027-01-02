package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceCellDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證擺牌層標示以產生它的位置條目送出、清除在位置條目被取代後仍送達、失敗只影響該收件者，以及移除期間不更新這張桌子。 */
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
        scanner = { _, _ -> error("These tests have no world to scan") },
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

        service.deliver(server, listOf(marker(connection, blocked(), entry)))

        assertSame(connection.listener.player, transport.sent.single())
        val ticket = ticketFor(entry)
        commit(ticket)
        assertEquals(setOf(connection), delivery.takeRecordedRecipients(ticket))
    }

    @Test
    fun `after the entry is replaced the old clear still arrives before the new marker`() {
        val old = environment.addTable(tableId)
        val connection = join()
        environment.locations.clear()
        val replacement = environment.addTable(tableId)

        service.deliver(server, listOf(marker(connection, cleared(), old), marker(connection, blocked(), replacement)))

        assertEquals(listOf(cleared(), blocked()), transport.payloads)
        assertEquals(List(2) { connection.listener.player }, transport.sent)
    }

    @Test
    fun `a refused marker skips the rest of that recipient's batch only`() {
        val old = environment.addTable(tableId)
        val refused = join()
        val other = join(Uuid.random())
        environment.locations.clear()
        val replacement = environment.addTable(tableId)

        service.deliver(
            server = server,
            deliveries = listOf(
                marker(refused, blocked(), old),
                marker(refused, cleared(), replacement),
                marker(other, blocked(), replacement),
            ),
        )

        assertSame(other.listener.player, transport.sent.single())
    }

    @Test
    fun `a failing recipient does not stop the others`() {
        val entry = environment.addTable(tableId)
        val failing = join()
        val other = join(Uuid.random())
        transport.failingPlayers += failing.listener.player

        service.deliver(server, listOf(marker(failing, cleared(), entry), marker(failing, blocked(), entry), marker(other, blocked(), entry)))

        assertSame(other.listener.player, transport.sent.single())
    }

    @Test
    fun `a failing clear of one table does not hold back another table's clear for the same connection`() {
        val otherTableId = Uuid.random()
        val entry = environment.addTable(tableId)
        val otherEntry = environment.addTable(otherTableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), entry), marker(connection, blocked(otherTableId), otherEntry, otherTableId)))
        transport.failingTables += tableId.toString()

        service.refresh(server)

        assertEquals(listOf(blocked(), blocked(otherTableId), cleared(otherTableId)), transport.payloads)
        transport.failingTables.clear()
        service.refresh(server)
        service.refresh(server)
        assertEquals(listOf(blocked(), blocked(otherTableId), cleared(otherTableId), cleared()), transport.payloads)
    }

    @Test
    fun `nothing is sent to a replaced connection`() {
        val entry = environment.addTable(tableId)
        val old = join()
        join()

        service.deliver(server, listOf(marker(old, cleared(), entry), marker(old, blocked(), entry)))

        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `a table that stops waiting is cleared on the next check`() {
        val entry = environment.addTable(tableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), entry)))

        service.refresh(server)

        assertEquals(listOf(blocked(), cleared()), transport.payloads)
    }

    @Test
    fun `a reconnected player is not cleared on the old connection`() {
        val entry = environment.addTable(tableId)
        val old = join()
        service.deliver(server, listOf(marker(old, blocked(), entry)))
        join()

        service.refresh(server)

        assertEquals(listOf(blocked()), transport.payloads)
    }

    @Test
    fun `a committed removal freezes the table and its delivery forgets the marker`() = runTest {
        val entry = environment.addTable(tableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), entry)))
        val ticket = ticketFor(entry)
        commit(ticket)

        service.refresh(server)
        assertEquals(listOf(blocked()), transport.payloads)

        assertTrue(delivery.sendRemoval(ticket) {})
        delivery.settleRemoval(ticket)
        service.refresh(server)

        assertEquals(listOf(blocked()), transport.payloads)
    }

    @Test
    fun `a committed removal that settles without delivery clears the marker afterwards`() {
        val entry = environment.addTable(tableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), entry)))
        val ticket = ticketFor(entry)
        commit(ticket)

        delivery.settleRemoval(ticket)
        service.refresh(server)

        assertEquals(listOf(blocked(), cleared()), transport.payloads)
    }

    /** 移除送出失敗時桌子維持凍結，檢查不送清除；重試成功後忘記舊標示，新登記的標示排在移除之後。 */
    @Test
    fun `a failed removal keeps the table frozen until the retry delivers it`() = runTest {
        val first = environment.addTable(tableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), first)))
        val ticket = ticketFor(first)
        commit(ticket)

        assertFailsWith<IllegalStateException> { delivery.sendRemoval(ticket) { error("queue full") } }
        service.refresh(server)
        assertEquals(listOf(blocked()), transport.payloads, "The held removal keeps the old marker without a clear")

        val replacement = environment.addTable(tableId)
        assertTrue(delivery.sendRemoval(ticket) {})
        delivery.settleRemoval(ticket)
        service.deliver(server, listOf(marker(connection, blockedElsewhere(), replacement)))

        assertEquals(listOf(blocked(), blockedElsewhere()), transport.payloads)
    }

    /** 較新的確定取代較舊的之後，舊確定結束不解除凍結；新確定送到之後，第三次登記的標示照常送出。 */
    @Test
    fun `a superseded commit settling does not unfreeze the newer commit`() = runTest {
        val first = environment.addTable(tableId)
        val connection = join()
        service.deliver(server, listOf(marker(connection, blocked(), first)))
        val firstTicket = ticketFor(first)
        commit(firstTicket)
        val second = environment.addTable(tableId)
        val secondTicket = ticketFor(second)
        commit(secondTicket)

        delivery.settleRemoval(firstTicket)
        service.refresh(server)
        assertTrue(delivery.hasCommittedRemoval(tableId))
        assertEquals(listOf(blocked()), transport.payloads, "The newer commit still freezes the table")

        val third = environment.addTable(tableId)
        assertTrue(delivery.sendRemoval(secondTicket) {})
        delivery.settleRemoval(secondTicket)
        service.deliver(server, listOf(marker(connection, blockedElsewhere(), third)))

        assertEquals(listOf(blocked(), blockedElsewhere()), transport.payloads)
    }

    /** 開始清理 [ticket]、刪除位置並確定移除，與清理成功時的順序相同。 */
    private fun commit(ticket: TableStateTicket) {
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)
        assertTrue(delivery.commitRemoval(ticket))
    }

    /** 送給 [connection] 的標示。 */
    private fun marker(
        connection: MinecraftObserverConnection,
        payload: TableSpaceObstructionPayloadDto,
        source: TableLocationEntry,
        table: Uuid = tableId,
    ) = TableSpaceObstructionDelivery(table, connection, payload, source)

    /**
     * 讓玩家以新的連線加入，取代先前的連線。
     *
     * @param id 玩家。
     * @return 新連線。
     */
    private fun join(id: Uuid = playerId): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(id, server)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, id).also(connections::connect)
    }

    /** 指定位置條目的票據。 */
    private fun ticketFor(entry: TableLocationEntry): TableStateTicket = delivery.ticketFor(entry) ?: error("table ticket missing")

    /** 擋住一格的標示。 */
    private fun blocked(table: Uuid = tableId): TableSpaceObstructionPayloadDto = cleared(table).copy(cells = listOf(TableSpaceCellDto(0, 65, 0)))

    /** 擋住另一格的標示。 */
    private fun blockedElsewhere(): TableSpaceObstructionPayloadDto = cleared().copy(cells = listOf(TableSpaceCellDto(1, 65, 0)))

    /** 清除標示。 */
    private fun cleared(table: Uuid = tableId): TableSpaceObstructionPayloadDto = TableSpaceObstructionPayloadDto(tableId = table.toString(), dimensionId = "minecraft:overworld", cells = emptyList())

    /** 在呼叫端直接執行的排程器。 */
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

        /** 送出時丟出例外的玩家。 */
        val failingPlayers = mutableListOf<ServerPlayer>()

        /** 送出時丟出例外的桌子。 */
        val failingTables = mutableSetOf<String>()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 解碼擺牌層標示封包並記下收件玩家與內容；對指定玩家或桌子模擬排入失敗。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: Identifier, buf: FriendlyByteBuf) {
            check(failingPlayers.none { it === player }) { "Enqueue failed" }
            val payload = bundledNetworkJson().decodeFromString(TableSpaceObstructionPayloadDto.serializer(), buf.readUtf())
            check(payload.tableId !in failingTables) { "Enqueue failed" }
            sent += player
            payloads += payload
        }

        override fun registerServerReceiver(
            channelId: Identifier,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }
}
