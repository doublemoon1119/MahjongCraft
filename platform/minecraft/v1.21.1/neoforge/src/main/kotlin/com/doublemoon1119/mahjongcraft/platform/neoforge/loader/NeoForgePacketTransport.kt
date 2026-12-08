package com.doublemoon1119.mahjongcraft.platform.neoforge.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ChannelDirection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PreparedPacket
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.neoforged.neoforge.network.PacketDistributor

/**
 * 以 NeoForge 的封包內容類型實作 [PacketTransport]。
 *
 * NeoForge 不允許把封包送給沒有協商過該頻道的連線，例如沒有安裝本 mod 的玩家。[isAvailable] 對這種連線回傳 false，
 * [sendToPlayer] 不建立也不送出封包，與其他載入器上對方忽略不認得的封包效果相同。
 */
object NeoForgePacketTransport : PacketTransport {
    override fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection) {
        NeoForgeChannelPayloads.declare(channelId, direction)
    }

    override fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket = PreparedPacket(channelId, NeoForgeChannelPayloads.wrap(channelId, buf))

    override fun dispatch(player: ServerPlayer, packet: PreparedPacket) {
        PacketDistributor.sendToPlayer(player, packet.native as CustomPacketPayload)
    }

    override fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean = player.connection.hasChannel(channelId)

    override fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit) {
        NeoForgeChannelPayloads.registerServerReceiver(channelId) { context, buf ->
            // 送往伺服器的遊玩封包一定來自伺服器上的玩家；context.listener() 是收件的那條連線的處理器。
            val listener = context.listener() as? ServerGamePacketListenerImpl ?: return@registerServerReceiver
            receiver(listener.player.server, listener, buf)
        }
    }
}
