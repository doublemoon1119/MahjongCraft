@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.service.automaticControlSnapshotFor
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncReplyDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.FakeTableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

/** 驗證重新同步的回覆只在玩家仍是請求那一場的在場真人時帶快照，並送回原請求的連線。 */
class AutomaticControlResyncReplySenderTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 世界執行期。 */
    private val runtime = WorldRuntimeTestSupport.runtime()

    /** 回覆閘門。 */
    private val gate = WorldReplyGate(
        source = WorldScopeSource(runtime.server).also { it.bindRuntime(runtime) },
        holder = WorldRuntimeHolder().also { it.publish(runtime) },
        dispatchers = ImmediateDispatchers,
    )

    /** 權威狀態。 */
    private val store = AuthoritativeStateStore()

    /** 玩家的場地歸屬。 */
    private val memberships = PlayerMembershipRepositoryImpl()

    /** 桌子位置與工作階段。 */
    private val environment = FakeTableStateDeliveryEnvironment()

    /** 玩家目前的連線。 */
    private val connections = ObserverConnectionRegistry()

    /** 桌子來源的有效性。 */
    private val delivery = TableStateDelivery(ImmediateDispatchers, environment, connections)

    /** 規則模組。 */
    private val bundledModules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 下一次查詢規則模組時執行一次的動作。快照在最後來源確認之後、記錄送出之前查詢規則模組。 */
    private var onNextModuleLookup: (() -> Unit)? = null

    /** 查詢規則模組時先執行 [onNextModuleLookup] 的規則模組。 */
    private val modules = object : MahjongModuleRegistry by bundledModules {
        override fun <T : MahjongRuleConfig> getModule(config: T): MahjongRuleModule<T> {
            onNextModuleLookup?.let { action ->
                onNextModuleLookup = null
                action()
            }
            return bundledModules.getModule(config)
        }
    }

    /** 受測的回覆送出器。 */
    private val sender = AutomaticControlResyncReplySender(
        authority = testServerSessionAuthority(store, memberships),
        tableStateDelivery = delivery,
        connections = connections,
        moduleRegistry = modules,
        json = bundledNetworkJson(),
    )

    /** 測試桌。 */
    private val tableId = Uuid.random().also(environment::addTable)

    /** 請求者。 */
    private val playerId = Uuid.random()

    /** 請求者的玩家。 */
    private val player = WorldRuntimeTestSupport.player(playerId, runtime.server)

    /** 請求者的連線。 */
    private val connection = MinecraftObserverConnection(WorldRuntimeTestSupport.connect(player, runtime.server), playerId).also(connections::connect)

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 建立請求者在座的對局，並讓請求者屬於這一桌。回傳對局的場次。 */
    private fun seatRequester(): Uuid = runBlocking {
        val state = FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            config = RiichiRuleConfig(),
        )
        componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).setTableState(state)
        assertTrue(memberships.claim(playerId, tableId))
        checkNotNull(store.state.value.games[tableId]).matchId
    }

    /** 送出一次請求並取回解碼後的回覆。 */
    private fun replyTo(request: AutomaticControlResyncRequestDto): List<AutomaticControlResyncReplyDto> {
        runBlocking { sender.reply(gate.replyTo(player), request) }
        assertTrue(transport.sent.all { it == player to MahjongChannels.automaticControlResyncReply.channelId })
        return transport.payloads.map { bundledNetworkJson().decodeFromString(AutomaticControlResyncReplyDto.serializer(), it) }
    }

    @Test
    fun `a seated player receives the snapshot and is recorded for the table removal`() {
        val matchId = seatRequester()
        val requestId = Uuid.random().toString()

        val replies = replyTo(AutomaticControlResyncRequestDto(requestId, tableId.toString(), matchId.toString()))

        val expected = checkNotNull(store.state.value.games[tableId]).automaticControlSnapshotFor(playerId, bundledModules).toDto()
        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, expected)), replies)
        val ticket = delivery.capture(tableId) ?: error("table ticket missing")
        assertTrue(delivery.beginRemoval(ticket))
        environment.removeTable(tableId)
        runBlocking { delivery.sendRemoval(ticket) { assertEquals(setOf(connection), delivery.takeRecordedRecipients(ticket)) } }
    }

    @Test
    fun `another match or a player outside the table receives no snapshot`() {
        val matchId = seatRequester()
        val requestId = Uuid.random().toString()

        val otherMatch = replyTo(AutomaticControlResyncRequestDto(requestId, tableId.toString(), Uuid.random().toString()))
        runBlocking { memberships.release(playerId, tableId) }
        transport.clear()
        val notMember = replyTo(AutomaticControlResyncRequestDto(requestId, tableId.toString(), matchId.toString()))

        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, snapshot = null)), otherMatch)
        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, snapshot = null)), notMember)
    }

    @Test
    fun `a removed table or malformed identifiers receive no snapshot`() {
        val matchId = seatRequester()
        val requestId = Uuid.random().toString()

        val malformed = replyTo(AutomaticControlResyncRequestDto(requestId, "not-a-uuid", matchId.toString()))
        environment.removeTable(tableId)
        transport.clear()
        val removed = replyTo(AutomaticControlResyncRequestDto(requestId, tableId.toString(), matchId.toString()))

        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, snapshot = null)), malformed)
        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, snapshot = null)), removed)
    }

    @Test
    fun `a removal that begins just before the snapshot is sent still receives a reply without snapshot`() {
        val matchId = seatRequester()
        val requestId = Uuid.random().toString()
        onNextModuleLookup = { assertTrue(delivery.beginRemoval(delivery.capture(tableId) ?: error("table ticket missing"))) }

        val replies = replyTo(AutomaticControlResyncRequestDto(requestId, tableId.toString(), matchId.toString()))

        assertEquals(listOf(AutomaticControlResyncReplyDto(requestId, snapshot = null)), replies)
    }

    @Test
    fun `an invalid request identifier gets no reply`() {
        val matchId = seatRequester()

        val replies = replyTo(AutomaticControlResyncRequestDto("", tableId.toString(), matchId.toString()))

        assertEquals(emptyList(), replies)
        assertTrue(transport.sent.isEmpty())
    }

    /** 在呼叫端直接執行的排程器。 */
    private object ImmediateDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Unconfined
        override val io: CoroutineDispatcher = Dispatchers.Unconfined
        override val main: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined
        override val aiDecisionParallelism: Int = 1
    }

    /** 記錄送給玩家的封包與內容。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家與頻道。 */
        val sent = mutableListOf<Pair<ServerPlayer, ResourceLocation>>()

        /** 依送出順序記錄的封包內容。 */
        val payloads = mutableListOf<String>()

        /** 清除已記錄的封包。 */
        fun clear() {
            sent.clear()
            payloads.clear()
        }

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf)

        override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) = record(player, packet.channelId, packet.native as FriendlyByteBuf)

        /**
         * 依序記下收件玩家與頻道，以及讀出的文字。
         *
         * @param player 收件玩家。
         * @param channelId 頻道識別碼。
         * @param buf 封包內容。
         */
        private fun record(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += player to channelId
            payloads += buf.readUtf()
        }

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = error("Not used in these tests")
    }
}
