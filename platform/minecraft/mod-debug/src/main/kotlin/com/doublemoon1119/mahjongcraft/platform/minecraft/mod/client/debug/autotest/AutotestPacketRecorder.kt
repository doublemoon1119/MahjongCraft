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
 * 記下伺服器送給一位玩家的指定頻道封包內容，依送出順序；封包照常交給原本的傳輸送出。
 *
 * - [install] 記下目前的封包傳輸並換上自己；[uninstall] 換回。兩者都在伺服器執行緒呼叫。
 * - 記下的是封包中的 JSON 文字，不改動要送出的緩衝區，也不另外配置需要釋放的緩衝區。
 *
 * @property playerId 要記錄的玩家。
 * @property channels 要記錄的頻道。
 */
internal class AutotestPacketRecorder(
    private val playerId: UUID,
    private val channels: Set<ResourceLocation>,
) : PacketTransport {
    /** 換上前的封包傳輸。還沒換上時為 null。 */
    private var delegate: PacketTransport? = null

    /** 記下的封包，依送出順序。 */
    private val recorded = mutableListOf<RecordedPacket>()

    /** 目前記下的封包。 */
    val packets: List<RecordedPacket>
        get() = synchronized(recorded) { recorded.toList() }

    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) {
        checkNotNull(delegate).declareChannel(channelId, direction)
    }

    /** 由原本的傳輸建立封包；要記錄的頻道另外保留一份共用內容的讀取位置，送給要記錄的玩家時才讀出。 */
    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket {
        // duplicate 與原緩衝區共用內容、不增加參照計數，讀取位置各自獨立，原緩衝區照常交給原本的傳輸。
        val content = if (channelId in channels) FriendlyByteBuf(buf.duplicate()) else null
        return PreparedPacket(channelId, RecordingPacket(content, checkNotNull(delegate).prepare(channelId, buf)))
    }

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        val recording = packet.native as RecordingPacket
        if (player.uuid == playerId && recording.content != null) {
            val text = recording.content.readUtf(Int.MAX_VALUE)
            synchronized(recorded) { recorded += RecordedPacket(packet.channelId, text) }
        }
        checkNotNull(delegate).dispatch(player, recording.packet)
    }

    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = checkNotNull(delegate).isAvailable(player, channelId)

    override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        checkNotNull(delegate).registerServerReceiver(channelId, receiver)
    }

    /** 記下目前的封包傳輸並換上自己。已換上時沒有作用。 */
    fun install() {
        if (delegate != null) return
        delegate = ModPackets.transport
        ModPackets.install(this)
    }

    /** 換回記下的封包傳輸。之後送出的封包不再記錄。 */
    fun uninstall() {
        val original = delegate ?: return
        if (ModPackets.transport === this) ModPackets.install(original)
    }

    /**
     * 一份記下的封包。
     *
     * @property channelId 頻道。
     * @property payload 封包中的 JSON 文字。
     */
    data class RecordedPacket(val channelId: ResourceLocation, val payload: String)

    /**
     * 原本的傳輸建立的封包，連同要記錄時讀取內容的位置。
     *
     * @property content 封包內容的讀取位置。不記錄的頻道為 null。
     * @property packet 原本的傳輸建立的封包。
     */
    private class RecordingPacket(val content: FriendlyByteBuf?, val packet: PreparedPacket)
}
