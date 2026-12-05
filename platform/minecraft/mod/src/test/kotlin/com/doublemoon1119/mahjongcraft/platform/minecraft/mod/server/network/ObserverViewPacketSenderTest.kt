@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScopeImpl
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledNetworkDtos
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證視圖送出器只送給玩家目前的連線、只送仍有效的桌子，並在清掉桌子內容時忘記已送過的角色資料。 */
class ObserverViewPacketSenderTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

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

    /** 記錄忘記角色資料的呼叫。 */
    private val characters = RecordingCharacterDelivery()

    /** 受測的送出器。 */
    private val sender = ObserverViewPacketSender(
        serverHolder = serverHolder,
        tableStateDelivery = delivery,
        analysisDtoMapper = ReadinessAnalysisDtoMapper(),
        playerIdentities = PlayerIdentitySender(ServerPlayerIdentityStore(serverHolder), serverHolder, ImmediateDispatchers, bundledNetworkJson()),
        characterSnapshots = characters,
        automaticControlSnapshotSender = UnusedAutomaticControl,
        replyGate = WorldRuntimeTestSupport.allocate(WorldReplyGate::class.java),
        scope = AppCoroutineScopeImpl(ImmediateDispatchers),
        json = bundledNetworkJson(),
        networkRegistries = DefaultNetworkDtoRegistries().apply { registerBundledNetworkDtos() },
    )

    /** 測試桌。 */
    private val tableId = Uuid.random().also(environment::addTable)

    /** 玩家。 */
    private val playerId = Uuid.random()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    @Test
    fun `a new epoch reaches the current connection and forgets every sent character`() {
        val connection = join()

        assertTrue(sender.beginEpoch(connection, epoch = 3L))

        assertEquals(listOf(connection.player() to MahjongChannels.beginEpoch.channelId), transport.sent)
        assertEquals(listOf(connection.player()), characters.forgottenAll)
    }

    @Test
    fun `nothing is sent to a replaced connection`() {
        val old = join()
        join()

        assertFalse(sender.beginEpoch(old, epoch = 3L))
        assertFalse(sender.send(old, tableId, epoch = 3L, view = ObserverView(ObserverBase.Vacant), source = null))
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `an empty table view forgets the table's characters so they are sent again later`() {
        val connection = join()

        assertTrue(sender.send(connection, tableId, epoch = 3L, view = ObserverView(ObserverBase.Vacant), source = null))
        assertTrue(sender.send(connection, tableId, epoch = 3L, view = ObserverView.HIDDEN, source = null))

        assertEquals(List(2) { connection.player() to MahjongChannels.observerView.channelId }, transport.sent)
        assertEquals(List(2) { connection.player() to tableId }, characters.forgotten)
    }

    @Test
    fun `a removed table only receives hidden`() {
        val connection = join()
        environment.removeTable(tableId)

        assertFalse(sender.send(connection, tableId, epoch = 3L, view = ObserverView(ObserverBase.Vacant), source = null))
        assertTrue(sender.send(connection, tableId, epoch = 3L, view = ObserverView.HIDDEN, source = null))

        assertEquals(listOf(connection.player() to MahjongChannels.observerView.channelId), transport.sent)
    }

    @Test
    fun `a removal reaches only the current connection and forgets the table's characters`() {
        val old = join()
        val current = join()
        val ticket = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)

        assertTrue(runBlocking { sender.invalidateVenue(setOf(old, current), tableId, ticket.requestId) })

        assertEquals(listOf(current.player() to MahjongChannels.tableRemoved.channelId), transport.sent)
        assertEquals(listOf(current.player() to tableId), characters.forgotten)
    }

    /**
     * 同 ID 的新來源在最後確認前登記時，舊移除一封都不送，也不取走舊通道的收件記錄；之後移除新來源時，收過舊內容的玩家
     * 即使沒有出現在請求的收件連線中，仍收到移除。
     */
    @Test
    fun `a removal rejected by a new source keeps old recipients for the next removal`() {
        val recipient = join()
        val old = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(old, recipient) {})
        assertTrue(delivery.beginRemoval(old))
        environment.removeTable(tableId)
        environment.addTable(tableId)

        assertFalse(runBlocking { sender.invalidateVenue(emptySet(), tableId, old.requestId) })
        assertTrue(transport.sent.isEmpty())

        delivery.finishRemoval(old)
        val replacement = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.beginRemoval(replacement))
        environment.removeTable(tableId)

        assertTrue(runBlocking { sender.invalidateVenue(emptySet(), tableId, replacement.requestId) })
        assertEquals(listOf(recipient.player() to MahjongChannels.tableRemoved.channelId), transport.sent)
    }

    /**
     * 舊移除取得票據後在交付鎖前等待，期間同 ID 的新來源登記、開始移除並刪除位置：舊移除恢復後一封都不送、不取走記錄，
     * 新來源的移除仍送給收過舊內容的玩家，而且只送一次。
     */
    @Test
    fun `a removal replaced while waiting for the delivery lock sends nothing`() = runBlocking {
        val recipient = join()
        val old = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.sendRecorded(old, recipient) {})
        assertTrue(delivery.beginRemoval(old))
        environment.removeTable(tableId)
        val otherTableId = Uuid.random().also(environment::addTable)
        val other = delivery.capture(otherTableId) ?: error("table ticket missing")
        val release = CompletableDeferred<Unit>()
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            delivery.prepareAndSend<Unit>(
                ticket = other,
                prepare = {
                    release.await()
                    null
                },
                send = {},
            )
        }
        val oldDelivery = async(start = CoroutineStart.UNDISPATCHED) { sender.invalidateVenue(setOf(recipient), tableId, old.requestId) }

        environment.addTable(tableId)
        val replacement = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.beginRemoval(replacement))
        environment.removeTable(tableId)
        release.complete(Unit)
        holder.join()

        assertFalse(oldDelivery.await())
        assertTrue(transport.sent.isEmpty())
        assertTrue(sender.invalidateVenue(emptySet(), tableId, replacement.requestId))
        assertEquals(listOf(recipient.player() to MahjongChannels.tableRemoved.channelId), transport.sent)
    }

    /** 讓玩家以新的連線加入，取代先前的連線。 */
    private fun join(): MinecraftObserverConnection {
        val player = WorldRuntimeTestSupport.player(playerId, server)
        val listener = WorldRuntimeTestSupport.connect(player, server)
        return MinecraftObserverConnection(listener, playerId).also(connections::connect)
    }

    /** 連線建立時的玩家。 */
    private fun MinecraftObserverConnection.player(): ServerPlayer = listener.player

    /** 記錄忘記角色資料的呼叫；這些測試不送角色資料。 */
    private class RecordingCharacterDelivery : AiCharacterSnapshotDelivery {
        /** 忘記單桌角色資料的玩家與桌子。 */
        val forgotten = mutableListOf<Pair<ServerPlayer, Uuid>>()

        /** 忘記全部角色資料的玩家。 */
        val forgottenAll = mutableListOf<ServerPlayer>()

        override fun sendAuthorized(player: ServerPlayer, tableId: Uuid, source: Any): Boolean = error("Not used in these tests")

        override fun forget(player: ServerPlayer, tableId: Uuid) {
            forgotten += player to tableId
        }

        override fun forgetAll(player: ServerPlayer) {
            forgottenAll += player
        }
    }

    /** 這些測試不送對局視圖，因此不會用到自動操作。 */
    private object UnusedAutomaticControl : AutomaticControlSnapshotSender {
        override suspend fun send(gameId: Uuid, playerId: Uuid) = error("Not used in these tests")

        override fun clear(playerId: Uuid) = error("Not used in these tests")

        override suspend fun sendTo(reply: PlayerReplyTarget, gameId: Uuid) = error("Not used in these tests")

        override suspend fun clearFor(reply: PlayerReplyTarget) = error("Not used in these tests")
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /** 只記錄送給玩家的封包。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家與頻道。 */
        val sent = mutableListOf<Pair<ServerPlayer, ResourceLocation>>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += player to channelId
        }

        override fun registerServerReceiver(
            channelId: ResourceLocation,
            receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit,
        ) = error("Not used in these tests")
    }
}
