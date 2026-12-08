package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID

/**
 * 扣住伺服器送給一位玩家的指定頻道封包，放行時依原本的順序送出，用來重現封包以不同順序到達用戶端。
 *
 * - [install] 記下目前的封包傳輸並換上自己；送給其他玩家或其他頻道的封包照常交給記下的傳輸。
 * - [release] 先換回記下的傳輸，再依扣住的順序送出全部封包，之後不再扣住。放行後再呼叫 [install] 沒有作用。
 * - 兩者都在伺服器執行緒呼叫。伺服器送封包也在伺服器執行緒，所以放行時不會有新封包插隊。
 *
 * @property playerId 要扣住封包的玩家。
 * @property channels 要扣住的頻道。
 */
internal class AutotestPacketGate(
    private val playerId: UUID,
    private val channels: Set<ResourceLocation>,
) : PacketTransport {
    /** 換上前的封包傳輸。還沒換上時為 null。 */
    private var delegate: PacketTransport? = null

    /** 扣住的封包，依送出順序。 */
    private val held = mutableListOf<HeldPacket>()

    /** 是否已放行。 */
    private var released = false

    /** 已扣住的各頻道封包數。 */
    val heldCounts: Map<ResourceLocation, Int>
        get() = synchronized(held) { held.groupingBy { it.packet.channelId }.eachCount() }

    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) {
        checkNotNull(delegate).declareChannel(channelId, direction)
    }

    /** 由記下的傳輸建立封包，包成自己的封包，送出時再決定扣住或交給記下的傳輸。 */
    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, checkNotNull(delegate).prepare(channelId, buf))

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        val inner = packet.native as PreparedPacket
        val kept = synchronized(held) {
            (!released && player.uuid == playerId && packet.channelId in channels).also { if (it) held += HeldPacket(player, inner) }
        }
        if (!kept) checkNotNull(delegate).dispatch(player, inner)
    }

    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = checkNotNull(delegate).isAvailable(player, channelId)

    override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        checkNotNull(delegate).registerServerReceiver(channelId, receiver)
    }

    /** 記下目前的封包傳輸並換上自己，開始扣住封包。 */
    fun install() {
        if (released || delegate != null) return
        delegate = ModPackets.transport
        ModPackets.install(this)
    }

    /** 換回記下的封包傳輸，再依扣住的順序送出全部封包；放行時對方已不能收的頻道略過。重複呼叫沒有作用。 */
    fun release() {
        val pending = synchronized(held) {
            released = true
            held.toList().also { held.clear() }
        }
        val original = delegate ?: return
        if (ModPackets.transport === this) ModPackets.install(original)
        pending.forEach { if (original.isAvailable(it.player, it.packet.channelId)) original.dispatch(it.player, it.packet) }
    }

    /**
     * 一份扣住的封包。
     *
     * @property player 收件玩家。
     * @property packet 記下的傳輸建立的封包。
     */
    private class HeldPacket(val player: ServerPlayer, val packet: PreparedPacket)
}
