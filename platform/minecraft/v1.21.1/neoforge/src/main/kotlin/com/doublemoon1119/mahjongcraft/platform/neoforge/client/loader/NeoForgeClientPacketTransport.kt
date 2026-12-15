package com.doublemoon1119.mahjongcraft.platform.neoforge.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientPacketTransport
import com.doublemoon1119.mahjongcraft.platform.neoforge.loader.NeoForgeChannelPayloads
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.PacketDistributor

/**
 * 以 NeoForge 的封包內容類型實作 [ClientPacketTransport]。
 *
 * 伺服器沒有協商該頻道時不送出，例如沒有安裝本 mod 的伺服器，理由與伺服器端相同。
 */
object NeoForgeClientPacketTransport : ClientPacketTransport {
    override fun sendToServer(channelId: ResourceLocation, buf: FriendlyByteBuf) {
        val connection = Minecraft.getInstance().connection ?: return
        if (!connection.hasChannel(channelId)) return
        PacketDistributor.sendToServer(NeoForgeChannelPayloads.wrap(channelId, buf))
    }

    override fun registerClientReceiver(channelId: ResourceLocation, receiver: (ClientPacketListener, FriendlyByteBuf) -> Unit) {
        NeoForgeChannelPayloads.registerClientReceiver(channelId) { context, buf ->
            // 以收到封包的連線為準，不從目前的用戶端反查，換線前送達的封包不會算到新連線。
            val connection = context.listener() as? ClientPacketListener ?: return@registerClientReceiver
            receiver(connection, buf)
        }
    }
}
