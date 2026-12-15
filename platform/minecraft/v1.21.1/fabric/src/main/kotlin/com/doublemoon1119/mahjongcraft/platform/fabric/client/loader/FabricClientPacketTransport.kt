package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricChannelPayloads
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientPacketTransport
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation

/** 以 Fabric API 的用戶端網路功能實作 [ClientPacketTransport]。封包型別由 [FabricChannelPayloads] 登記。 */
object FabricClientPacketTransport : ClientPacketTransport {
    override fun sendToServer(channelId: ResourceLocation, buf: FriendlyByteBuf) {
        ClientPlayNetworking.send(FabricChannelPayloads.wrap(channelId, buf))
    }

    override fun registerClientReceiver(channelId: ResourceLocation, receiver: (ClientPacketListener, FriendlyByteBuf) -> Unit) {
        ClientPlayNetworking.registerGlobalReceiver(FabricChannelPayloads.type(channelId)) { payload, context ->
            // 以收到封包的連線為準，不從目前的用戶端反查，換線前送達的封包不會算到新連線。
            receiver(context.player().connection, FabricChannelPayloads.unwrap(payload))
        }
    }
}
