package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf

/** 載入器提供的封包收送方式中，只在用戶端使用的部分。 */
interface ClientPacketTransport {
    /**
     * 從用戶端送一個封包給伺服器。
     *
     * @param channelId 頻道識別碼。
     * @param buf 封包內容。
     */
    fun sendToServer(channelId: Identifier, buf: FriendlyByteBuf)

    /**
     * 登記用戶端收到這個頻道的封包時的處理。
     *
     * - [receiver] 依載入器在網路執行緒或用戶端主執行緒上呼叫。
     * - 封包內容只在呼叫期間有效。
     *
     * @param channelId 頻道識別碼。
     * @param receiver 收到送來封包的連線與封包內容。
     */
    fun registerClientReceiver(channelId: Identifier, receiver: (ClientPacketListener, FriendlyByteBuf) -> Unit)
}
