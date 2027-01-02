package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.Entity
import sun.misc.Unsafe
import java.util.UUID
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** [AutotestPacketGate] 扣住、放行與丟掉封包，換上與換回都不蓋掉別的收送方式，也不留到它的伺服器之後。 */
class AutotestPacketGateTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 換上前的收送方式，記下收到的封包。 */
    private val base = RecordingTransport()

    /** 換上的伺服器。 */
    private val server = server()

    /** 要扣住封包的玩家。 */
    private val player = player(UUID.randomUUID(), server)

    /** 換上的伺服器上的另一位玩家。 */
    private val other = player(UUID.randomUUID(), server)

    /** 換上前先放好原本的收送方式。 */
    @BeforeTest
    fun installBase() {
        ModPackets.install(base)
    }

    /**
     * 經目前的收送方式送出一份封包。
     *
     * @param to 收件玩家。
     * @param channel 頻道。
     * @param payload 封包的識別內容。
     */
    private fun send(to: ServerPlayer, channel: Identifier, payload: String) {
        val transport = ModPackets.transport
        val inner = PreparedPacket(channel, payload)
        transport.dispatch(to, if (transport === base) inner else PreparedPacket(channel, inner))
    }

    /** 扣住受扣頻道送給那位玩家的封包，其他照常送出；放行時換回並依順序送出。 */
    @Test
    fun `held packets are released in order after the transport is restored`() {
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        send(player, HELD, "1")
        send(player, OTHER, "2")
        send(other, HELD, "3")
        send(player, HELD, "4")
        assertEquals(listOf("2", "3"), base.payloads)
        assertEquals(mapOf(HELD to 2), gate.heldCounts)
        gate.release()
        assertSame(base, ModPackets.transport)
        assertEquals(listOf("2", "3", "1", "4"), base.payloads)
    }

    /** 丟掉時換回原本的收送方式、不送出扣住的封包；之後換上沒有作用，轉交照常。 */
    @Test
    fun `a discarded gate restores the transport and never installs again`() {
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        send(player, HELD, "held")
        gate.discard()
        assertSame(base, ModPackets.transport)
        gate.install()
        assertSame(base, ModPackets.transport)
        gate.dispatch(player, PreparedPacket(HELD, PreparedPacket(HELD, "after")))
        gate.release()
        assertEquals(listOf("after"), base.payloads)
    }

    /** 別的伺服器的玩家收到封包：先丟掉再轉交。 */
    @Test
    fun `a packet for another server discards the gate`() {
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        send(player, HELD, "held")
        send(player(player.uuid, server()), HELD, "later")
        assertSame(base, ModPackets.transport)
        assertTrue(gate.heldCounts.isEmpty())
        assertEquals(listOf("later"), base.payloads)
    }

    /** 伺服器停止時丟掉它換上的收送方式，別的伺服器的不動。 */
    @Test
    fun `stopping a server discards only its gates`() {
        val otherServer = server()
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        AutotestPacketGate.discardOwnedBy(otherServer)
        assertSame(gate, ModPackets.transport)
        AutotestPacketGate.discardOwnedBy(server)
        assertSame(base, ModPackets.transport)
    }

    /** 換回時已不在最上層：不蓋掉之後換上的收送方式，留在中間照常轉交。 */
    @Test
    fun `a gate below another wrapper does not overwrite it`() {
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        val top = RecordingTransport(delegate = gate)
        assertTrue(ModPackets.replace(gate, top))
        gate.discard()
        assertSame(top, ModPackets.transport)
        gate.dispatch(player, PreparedPacket(HELD, PreparedPacket(HELD, "through")))
        assertEquals(listOf("through"), base.payloads)
    }

    /**
     * 伺服器停止時扣住的封包還在、放行還在排隊，而它上面另有收送方式：丟掉扣住的封包，之後的放行沒有作用；
     * 上層換回時略過已結束的它，回到原本的收送方式。
     */
    @Test
    fun `a stopped gate below another wrapper is skipped when the wrapper is removed`() {
        val gate = AutotestPacketGate(player.uuid, setOf(HELD), server)
        gate.install()
        send(player, HELD, "held")
        val top = AutotestPacketRecorder(player.uuid, emptySet()).also { it.install() }
        AutotestPacketGate.discardOwnedBy(server)
        assertSame(top, ModPackets.transport)
        gate.release()
        assertTrue(gate.heldCounts.isEmpty())
        top.uninstall()
        assertSame(base, ModPackets.transport)
        assertTrue(base.payloads.isEmpty())
    }

    /** 換回的記錄留在別的收送方式下面時照常轉交，但不再記錄。 */
    @Test
    fun `an uninstalled recorder below another wrapper stops recording`() {
        val recorder = AutotestPacketRecorder(player.uuid, setOf(HELD)).also { it.install() }
        val gate = AutotestPacketGate(player.uuid, emptySet(), server).also { it.install() }
        recorder.uninstall()
        assertSame(gate, ModPackets.transport)
        ModPackets.transport.sendToPlayer(player, HELD, payload("after"))
        assertTrue(recorder.packets.isEmpty())
        assertEquals(1, base.payloads.size)
        gate.discard()
        assertSame(base, ModPackets.transport)
    }

    /**
     * 記下收到的封包內容；有 [delegate] 時另外轉交給它。
     *
     * @property delegate 轉交的收送方式。
     */
    private class RecordingTransport(private val delegate: PacketTransport? = null) : PacketTransport {
        /** 收到的封包內容，依收到順序。 */
        val payloads = mutableListOf<String>()

        override fun declareChannel(channelId: Identifier, direction: ChannelDirection) = Unit

        override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, buf.toString(Charsets.UTF_8))

        override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
            payloads += packet.native.toString()
            delegate?.dispatch(player, packet)
        }

        override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = true

        override fun registerServerReceiver(channelId: Identifier, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) = Unit
    }

    private companion object {
        /** 受扣的頻道。 */
        val HELD: Identifier = checkNotNull(Identifier.tryParse("mahjongcraft:held"))

        /** 不受扣的頻道。 */
        val OTHER: Identifier = checkNotNull(Identifier.tryParse("mahjongcraft:other"))

        /**
         * 封包內容：一段 JSON 文字。
         *
         * @param text 文字。
         * @return 緩衝區。
         */
        fun payload(text: String): FriendlyByteBuf = FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(text) }

        /** 配置略過建構的物件。 */
        val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

        /** @return 略過建構的伺服器，只用來比較身分。 */
        fun server(): MinecraftServer {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            return unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer
        }

        /**
         * 建立略過建構、只有身分與伺服器的玩家。
         *
         * @param id 玩家 UUID。
         * @param server 玩家所在的伺服器。
         * @return 玩家。
         */
        @Suppress("DEPRECATION") // 測試以 JDK 內部工具寫入略過建構子的物件，沒有其他方式。
        fun player(id: UUID, server: MinecraftServer): ServerPlayer {
            val player = unsafe.allocateInstance(ServerPlayer::class.java) as ServerPlayer
            unsafe.putObject(player, unsafe.objectFieldOffset(Entity::class.java.getDeclaredField("uuid")), id)
            unsafe.putObject(player, unsafe.objectFieldOffset(ServerPlayer::class.java.getDeclaredField("server")), server)
            return player
        }
    }
}
