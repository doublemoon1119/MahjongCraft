package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.S2CRoundResultIdentityChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.readRoundResultIdentity
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，只在收包的連線仍是目前的連線時處理。格式不符的封包丟棄。
 *
 * @param handler 主執行緒上的接收處理，收到收包的連線與身分。
 */
fun S2CRoundResultIdentityChannel.registerClientReceiver(handler: (ClientPacketListener, RoundResultKey) -> Unit) {
    ClientModPackets.transport.registerClientReceiver(channelId) { connection, buf ->
        val key = try {
            readRoundResultIdentity(buf)
        } catch (error: RuntimeException) {
            // 長度不足時 Netty 丟出的是 RuntimeException。
            logger.debug("Dropped an unreadable message on {}", channelId, error)
            return@registerClientReceiver
        }
        if (key == null) {
            logger.debug("Dropped a malformed message on {}", channelId)
            return@registerClientReceiver
        }
        val client = Minecraft.getInstance()
        client.execute { if (client.connection === connection) handler(connection, key) }
    }
}
