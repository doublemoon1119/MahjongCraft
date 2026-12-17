package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.S2CResultChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.readResultFrame
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientPacketListener

/**
 * 註冊客戶端接收器。同步讀取 buffer 後交回主執行緒，只在收包的連線仍是目前的連線時處理。格式不符、超過上限或無法解碼的封包丟棄。
 *
 * @param json 線路序列化設定。
 * @param handler 主執行緒上的接收處理，收到收包的連線、場次身分與正文。
 */
fun <T> S2CResultChannel<T>.registerClientReceiver(json: NetworkJson, handler: (ClientPacketListener, ResultMatchKey, T) -> Unit) {
    ClientModPackets.transport.registerClientReceiver(channelId) { connection, buf ->
        val read = try {
            readResultFrame(buf, maxPayloadBytes)
        } catch (error: RuntimeException) {
            // 長度不足或字串編碼錯誤時，Netty 與 Minecraft 丟出的都是 RuntimeException。
            logger.debug("Dropped an unreadable message on {}", channelId, error)
            return@registerClientReceiver
        }
        if (read == null) {
            logger.debug("Dropped an oversized or malformed message on {}", channelId)
            return@registerClientReceiver
        }
        val client = Minecraft.getInstance()
        client.execute {
            if (client.connection !== connection) return@execute
            val value = try {
                json.decodeFromString(serializer, read.second)
            } catch (error: IllegalArgumentException) {
                logger.debug("Dropped a message on {} that could not be decoded", channelId, error)
                return@execute
            }
            handler(connection, read.first, value)
        }
    }
}
