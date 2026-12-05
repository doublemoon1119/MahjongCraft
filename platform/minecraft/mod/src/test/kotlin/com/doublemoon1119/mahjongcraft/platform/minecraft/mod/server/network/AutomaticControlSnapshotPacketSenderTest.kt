@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.MainOnlyDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldScopeSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 驗證請求型的自動操作清除在送出當下才判斷玩家是否在對局中。 */
class AutomaticControlSnapshotPacketSenderTest {
    /** 記錄送給玩家的封包。 */
    private val transport = RecordingTransport()

    /** 每個測試使用新的記錄用收送方式。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(transport)
    }

    /** 等主執行緒期間玩家都不在對局中時，清除照常送給請求的連線。 */
    @Test
    fun `a player outside any game receives the clear`() {
        val fixture = Fixture()

        fixture.clearLater()
        fixture.main.drain()

        assertEquals(listOf(fixture.requester to MahjongChannels.automaticControlSnapshot.channelId), transport.sent)
    }

    /** 請求之後、送出之前玩家加入的對局開始時，不送清除，新對局的自動操作不會被抹掉。 */
    @Test
    fun `a game started while the clear waits keeps its automatic controls`() {
        val fixture = Fixture()

        fixture.clearLater()
        assertTrue(transport.sent.isEmpty())
        runBlocking {
            componentValidatedGameRepository(fixture.store).setTableState(
                state = FakeTableStateFactory.create(
                    id = Uuid.random(),
                    players = listOf(FakeMahjongPlayerFactory.create(id = fixture.requester.uuid.toKotlinUuid())),
                    config = RiichiRuleConfig(),
                ),
            )
        }
        fixture.main.drain()

        assertTrue(transport.sent.isEmpty(), "the clear wiped automatic controls of a game that started while it waited")
    }

    /** 一次清除請求的測試環境：已發布、就緒的存檔，以開著的連線加入的請求者，以及排隊執行的主執行緒。 */
    private class Fixture {
        /** 排隊執行的主執行緒。 */
        val main = QueuedDispatcher()

        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 請求者。 */
        val requester: ServerPlayer

        /** 被測的送出者。 */
        private val sender: AutomaticControlSnapshotPacketSender

        /** 請求者的回覆閘門。 */
        private val gate: WorldReplyGate

        init {
            val runtime = WorldRuntimeTestSupport.runtime()
            val holder = WorldRuntimeHolder().also { it.publish(runtime) }
            gate = WorldReplyGate(source = WorldScopeSource(runtime.server).also { it.bindRuntime(runtime) }, holder = holder, dispatchers = MainOnlyDispatchers(main))
            requester = WorldRuntimeTestSupport.player(Uuid.random(), runtime.server).also { WorldRuntimeTestSupport.connect(it, runtime.server) }
            sender = AutomaticControlSnapshotPacketSender(
                serverHolder = WorldRuntimeTestSupport.allocate(ServerHolder::class.java),
                stateStore = store,
                memberships = PlayerMembershipRepositoryImpl(),
                tableStateDelivery = WorldRuntimeTestSupport.allocate(TableStateDelivery::class.java),
                connections = ObserverConnectionRegistry(),
                moduleRegistry = MahjongModuleRegistryImpl(),
                json = bundledNetworkJson(),
            )
        }

        /** 從背景開始一次清除請求；它會停在等主執行緒的地方。 */
        fun clearLater() {
            val reply = gate.replyTo(requester)
            CoroutineScope(Dispatchers.Unconfined).launch { sender.clearFor(reply) }
            assertEquals(1, main.tasks.size, "the clear did not wait for the main thread")
        }
    }

    /** 只記錄送給玩家的封包。 */
    private class RecordingTransport : PacketTransport {
        /** 依送出順序記錄的收件玩家與頻道。 */
        val sent = mutableListOf<Pair<ServerPlayer, ResourceLocation>>()

        override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

        override fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
            sent += player to channelId
        }

        override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = error("Not used in these tests")
    }
}
