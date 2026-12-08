package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.protocol.Packet
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl

/** 以 Fabric API 的網路功能實作 [PacketTransport]。 */
object FabricPacketTransport : PacketTransport {
    /** Fabric 在登記接收時自動告知對方有哪些頻道，不需要事先宣告。 */
    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) = Unit

    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, ServerPlayNetworking.createS2CPacket(channelId, buf))

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        player.connection.send(packet.native as Packet<*>)
    }

    /** 對方忽略不認得的頻道，所以一律可以送。 */
    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = true

    override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        // 網路執行緒上的回呼；第三個參數是收件的遊玩連線處理器。
        ServerPlayNetworking.registerGlobalReceiver(channelId) { server, _, listener, buf, _ -> receiver(server, listener, buf) }
    }
}
