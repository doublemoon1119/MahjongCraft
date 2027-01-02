package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarkerChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.SharedConstants
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import sun.misc.Unsafe
import java.lang.reflect.Proxy
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** [MinecraftResultMarkerEnvironment] 送出標記的真實路徑。 */
class MinecraftResultMarkerEnvironmentTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 受測物件。交付、連線與桌子來源在送出路徑中用不到。 */
    private val environment = MinecraftResultMarkerEnvironment(
        delivery = allocate(ObserverResultDelivery::class.java),
        audience = unusable(ObserverAudienceSource::class.java),
        tableStateDelivery = allocate(TableStateDelivery::class.java),
        json = NetworkJson(DefaultNetworkDtoRegistries()),
    )

    /** 收件玩家。 */
    private val player = allocate(ServerPlayer::class.java)

    /** 標記頻道在第一次使用時向收送方式宣告，先放好一個。 */
    @BeforeTest
    fun installTransport() {
        ModPackets.install(RecordingTransport(available = true))
    }

    /** 玩家不能收標記頻道時丟出例外，也不建立或送出封包。 */
    @Test
    fun `an unavailable channel fails without sending`() {
        val transport = RecordingTransport(available = false)

        val failure = assertFailsWith<IllegalStateException> { environment.sendMarker(transport, player, AutotestMarker(RUN_ID, 3)) }

        assertTrue(failure.message.orEmpty().contains("not available"), failure.message)
        assertEquals(emptyList(), transport.prepared)
        assertEquals(emptyList(), transport.dispatched)
    }

    /** 頻道可以用時建立並送出一個標記封包。 */
    @Test
    fun `an available channel sends one marker packet`() {
        val transport = RecordingTransport(available = true)

        environment.sendMarker(transport, player, AutotestMarker(RUN_ID, 3))

        val channelId = AutotestMarkerChannel.channel.channelId
        assertEquals(listOf(channelId), transport.prepared)
        assertEquals(listOf(channelId), transport.dispatched)
    }

    /**
     * 記下建立與送出的頻道。
     *
     * @property available 玩家能不能收任何頻道。
     */
    private class RecordingTransport(private val available: Boolean) : PacketTransport {
        /** 依序建立的頻道。 */
        val prepared = mutableListOf<Identifier>()

        /** 依序送出的頻道。 */
        val dispatched = mutableListOf<Identifier>()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket {
            prepared += channelId
            return PreparedPacket(channelId, buf)
        }

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
            dispatched += packet.channelId
        }

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = available

        override fun registerServerReceiver(channelId: Identifier, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = Unit
    }

    private companion object {
        /** 測試的執行識別碼。 */
        const val RUN_ID = "run"

        /** 不經建構子配置物件。 */
        val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

        init {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }

        /**
         * 不經建構子配置一個物件，只當作不會被讀的參數。
         *
         * @param type 類別。
         * @return 物件。
         */
        fun <T> allocate(type: Class<T>): T = type.cast(unsafe.allocateInstance(type))

        /**
         * 建立一個呼叫任何方法都丟錯的介面實作，只當作不會被用到的參數。
         *
         * @param type 介面。
         * @return 實作。
         */
        fun <T> unusable(type: Class<T>): T = type.cast(
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> throw UnsupportedOperationException(method.name) },
        )
    }
}
