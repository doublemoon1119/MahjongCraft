package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 扣住伺服器送給一位玩家的指定頻道封包，放行時依原本的順序送出，用來重現封包以不同順序到達用戶端。
 *
 * - [install] 記下目前的封包傳輸並換上自己；送給其他玩家或其他頻道的封包照常交給記下的傳輸。
 * - [release] 先換回記下的傳輸，再依扣住的順序送出全部封包，之後不再扣住。
 * - [discard] 結束扣住並丟掉扣住的封包，可在任何執行緒呼叫，用在伺服器端的放行沒有完成時。
 * - 放行或丟掉之後就結束了：之後的 [install] 沒有作用，封包都照常轉交，也不再記著換上的伺服器。換回見 [restoreSlot]：
 *   自己已不在最上層（之後換上了別的收送方式）時留在中間照常轉交，上層換回時略過自己。
 * - 換上的伺服器之外的玩家收到封包時，先丟掉扣住的封包並結束，再轉交這份封包。伺服器停止時也丟掉它換上的，見 [discardOwnedBy]。
 * - 順序：送給這位玩家的受扣頻道封包都在伺服器執行緒送出，[release] 也在伺服器執行緒執行，所以放行時不會有新封包插隊。
 *
 * @property playerId 要扣住封包的玩家。
 * @property channels 要扣住的頻道。
 * @param owner 換上這個收送方式的伺服器。
 */
internal class AutotestPacketGate(
    private val playerId: UUID,
    private val channels: Set<Identifier>,
    owner: MinecraftServer,
) : AutotestTransportWrapper {
    /** 保護換上、結束與扣住的決定。 */
    private val lock = Any()

    /** 換上前的封包傳輸。還沒換上時為 null。 */
    @Volatile
    private var delegate: PacketTransport? = null

    /** 換上這個收送方式的伺服器。結束後為 null。 */
    @Volatile
    private var owner: MinecraftServer? = owner

    /** 扣住的封包，依送出順序。 */
    private val held = mutableListOf<HeldPacket>()

    /** 是否已放行或丟掉。 */
    @Volatile
    private var ended = false

    override val retired: Boolean
        get() = ended

    override val forwardTo: PacketTransport?
        get() = delegate

    /** 已扣住的各頻道封包數。 */
    val heldCounts: Map<Identifier, Int>
        get() = synchronized(lock) { held.groupingBy { it.packet.channelId }.eachCount() }

    override fun declareChannel(channelId: Identifier, direction: ChannelDirection) {
        checkNotNull(delegate).declareChannel(channelId, direction)
    }

    /** 由記下的傳輸建立封包，包成自己的封包，送出時再決定扣住或交給記下的傳輸。 */
    override fun prepare(channelId: Identifier, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, checkNotNull(delegate).prepare(channelId, buf))

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        val inner = packet.native as PreparedPacket
        val kept = synchronized(lock) {
            if (!ended && player.gameServer !== owner) endLocked()
            (!ended && player.uuid == playerId && packet.channelId in channels).also { if (it) held += HeldPacket(player, inner) }
        }
        if (!kept) checkNotNull(delegate).dispatch(player, inner)
    }

    override fun isAvailable(player: ServerPlayer, channelId: Identifier): Boolean = checkNotNull(delegate).isAvailable(player, channelId)

    override fun registerServerReceiver(channelId: Identifier, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        checkNotNull(delegate).registerServerReceiver(channelId, receiver)
    }

    /** 記下目前的封包傳輸並換上自己，開始扣住封包。已換上或已結束時沒有作用。 */
    fun install() {
        synchronized(lock) {
            if (ended || delegate != null) return
            while (true) {
                val current = ModPackets.transport
                delegate = current
                if (ModPackets.replace(current, this)) break
            }
            installed += this
        }
    }

    /** 換回記下的封包傳輸，再依扣住的順序送出全部封包；放行時對方已不能收的頻道略過。已結束時沒有作用。在伺服器執行緒呼叫。 */
    fun release() {
        val pending = synchronized(lock) {
            if (ended) return
            held.toList().also { endLocked() }
        }
        val original = delegate ?: return
        pending.forEach { if (original.isAvailable(it.player, it.packet.channelId)) original.dispatch(it.player, it.packet) }
    }

    /** 結束扣住，換回記下的封包傳輸並丟掉扣住的封包。已結束時沒有作用。可在任何執行緒呼叫。 */
    fun discard() {
        synchronized(lock) { if (!ended) endLocked() }
    }

    /** 結束：不再扣住，丟掉扣住的封包，忘記換上的伺服器，自己仍在最上層時換回。在 [lock] 內呼叫。 */
    private fun endLocked() {
        ended = true
        held.clear()
        owner = null
        if (delegate != null) restoreSlot()
        installed -= this
    }

    /**
     * 一份扣住的封包。
     *
     * @property player 收件玩家。
     * @property packet 記下的傳輸建立的封包。
     */
    private class HeldPacket(val player: ServerPlayer, val packet: PreparedPacket)

    /** 換上中的收送方式。 */
    companion object {
        /** 已換上、還沒結束的收送方式。 */
        private val installed: MutableSet<AutotestPacketGate> = ConcurrentHashMap.newKeySet()

        /**
         * 丟掉 [server] 換上的全部收送方式。伺服器停止時呼叫。
         *
         * @param server 停止的伺服器。
         */
        fun discardOwnedBy(server: MinecraftServer) {
            installed.filter { it.owner === server }.forEach(AutotestPacketGate::discard)
        }
    }
}
