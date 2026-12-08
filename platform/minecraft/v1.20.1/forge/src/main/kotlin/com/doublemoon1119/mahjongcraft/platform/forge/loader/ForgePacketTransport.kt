package com.doublemoon1119.mahjongcraft.platform.forge.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.network.NetworkEvent

/** 以 Forge 的事件頻道實作 [PacketTransport]。封包以原版的自訂資料封包傳送。 */
object ForgePacketTransport : PacketTransport {
    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) {
        ForgeNetworkChannels.declare(channelId)
    }

    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, ClientboundCustomPayloadPacket(channelId, buf))

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        player.connection.send(packet.native as ClientboundCustomPayloadPacket)
    }

    /** 對方忽略不認得的頻道，所以一律可以送。 */
    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

    override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        ForgeNetworkChannels.channel(channelId).registerObject(ServerPayloadListener(receiver))
    }
}

/**
 * 頻道上用戶端送來的封包的處理。
 *
 * @property receiver 收到伺服器、收件的連線處理器與封包內容。
 */
private class ServerPayloadListener(private val receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
    /**
     * 在網路執行緒上把封包交給 [receiver]。
     *
     * @param event 用戶端送來的封包。
     */
    @SubscribeEvent
    fun onPayload(event: NetworkEvent.ClientCustomPayloadEvent) {
        val context = event.source.get()
        val player = context.sender ?: return
        // 收件的連線處理器取自收件連線本身，不經玩家欄位反查。
        val listener = context.networkManager.packetListener as? ServerGamePacketListenerImpl ?: return
        receiver(player.server, listener, event.payload)
        context.packetHandled = true
    }
}
