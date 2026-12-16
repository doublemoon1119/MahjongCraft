package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MAX_PAYLOAD_LENGTH
import io.netty.buffer.Unpooled
import net.minecraft.network.FriendlyByteBuf

/**
 * 從客戶端傳送一份符合頻道限制的要求。
 *
 * @param json 線路序列化設定。
 * @param value 要傳送的線路資料。
 */
fun <T> C2SChannel<T>.sendToServer(json: NetworkJson, value: T) {
    val buf = FriendlyByteBuf(Unpooled.buffer())
    val encoded = json.encodeToString(serializer, value)
    require(maxPayloadBytes == null || encoded.toByteArray(Charsets.UTF_8).size <= maxPayloadBytes) { "Channel request exceeds its payload limit" }
    buf.writeUtf(encoded, MAX_PAYLOAD_LENGTH)
    ClientModPackets.transport.sendToServer(channelId, buf)
}
