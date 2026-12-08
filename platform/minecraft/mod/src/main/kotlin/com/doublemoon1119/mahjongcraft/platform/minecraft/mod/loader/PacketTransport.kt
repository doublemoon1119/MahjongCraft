package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl

/**
 * 載入器提供的封包收送方式中，伺服器與用戶端都會用到的部分。
 *
 * 每個頻道以 [ResourceLocation] 識別，封包內容是原始的 [FriendlyByteBuf]。
 */
interface PacketTransport {
    /**
     * 宣告一個頻道。連線時需要事先知道雙方有哪些頻道的載入器，在這裡建立頻道。
     *
     * - 每個頻道在收送任何封包之前宣告一次，伺服器與用戶端都會宣告。
     * - 每個頻道只往一個方向送。
     *
     * @param channelId 頻道識別碼。
     * @param direction 頻道上的封包往哪個方向送。
     */
    fun declareChannel(channelId: ResourceLocation, direction: ChannelDirection)

    /**
     * 建立要從伺服器送給玩家的封包，還不送出。建立失敗時沒有送出任何東西，可以重新建立。
     *
     * @param channelId 頻道識別碼。
     * @param buf 封包內容。之後交給建立的封包，不再另外使用。
     * @return 建立的封包。
     */
    fun prepare(channelId: ResourceLocation, buf: FriendlyByteBuf): PreparedPacket

    /**
     * 把以 [prepare] 建立的封包交給傳輸層送給玩家。丟錯時呼叫端不能假定封包沒有排入。
     *
     * @param player 收到封包的玩家。
     * @param packet 以 [prepare] 建立的封包。
     */
    fun dispatch(player: ServerPlayer, packet: PreparedPacket)

    /**
     * 判斷可不可以把這個頻道的封包送給玩家。
     *
     * - 載入器有協商過雙方頻道時（例如 NeoForge），對方沒有這個頻道就回傳 false。不送與對方忽略不認得的頻道效果相同。
     * - 載入器沒有協商時一律回傳 true，對方不認得的頻道由對方忽略；true 不保證對方認得這個頻道。
     *
     * @param player 收件玩家。
     * @param channelId 頻道識別碼。
     * @return 可以嘗試送出時為 true。
     */
    fun isAvailable(player: ServerPlayer, channelId: ResourceLocation): Boolean

    /**
     * 從伺服器送一個封包給玩家：玩家能收這個頻道時依序 [prepare] 與 [dispatch]，不能收時不送。
     *
     * @param player 收到封包的玩家。
     * @param channelId 頻道識別碼。
     * @param buf 封包內容。
     */
    fun sendToPlayer(player: ServerPlayer, channelId: ResourceLocation, buf: FriendlyByteBuf) {
        if (isAvailable(player, channelId)) dispatch(player, prepare(channelId, buf))
    }

    /**
     * 登記伺服器收到這個頻道的封包時的處理。
     *
     * - [receiver] 依載入器在網路執行緒或伺服器主執行緒上呼叫。
     * - 封包內容只在呼叫期間有效。
     * - 連線處理器是收到這個封包的那條遊玩連線，由載入器在最早能取得的邊界給出；同一條連線上重生時不變，重新登入時是新的。
     *
     * @param channelId 頻道識別碼。
     * @param receiver 收到伺服器、收件的連線處理器與封包內容。
     */
    fun registerServerReceiver(channelId: ResourceLocation, receiver: (MinecraftServer, ServerGamePacketListenerImpl, FriendlyByteBuf) -> Unit)
}
