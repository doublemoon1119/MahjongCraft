package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.ConcurrentHashMap

/**
 * 一個存檔的客戶端→伺服器封包處理。
 *
 * - 每個頻道在一個存檔內最多一個處理；重複登記會丟例外。
 * - 處理在伺服器主執行緒呼叫，參數與 [C2SChannel.registerServerReceiver] 的處理函式相同。
 * - 沒有登記處理的頻道收到的封包直接丟棄。
 */
@MahjongCraftInternalApi
class WorldPacketHandlers {
    /** 以頻道為鍵的處理函式。 */
    private val handlers = ConcurrentHashMap<C2SChannel<*>, (MinecraftServer, ServerPlayer, Any?) -> Unit>()

    /**
     * 登記一個頻道在這個存檔的處理。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param channel 頻道。
     * @param handler 伺服器主執行緒上的處理函式。
     */
    fun <T> on(channel: C2SChannel<T>, handler: (MinecraftServer, ServerPlayer, T) -> Unit) {
        @Suppress("UNCHECKED_CAST") // 鍵與值以同一個頻道配對，取出時型別一致。
        val erased = handler as (MinecraftServer, ServerPlayer, Any?) -> Unit
        check(handlers.putIfAbsent(channel, erased) == null) { "A handler for ${channel.channelId} is already registered in this world" }
    }

    /** @return 這個存檔已登記處理的頻道。 */
    fun registeredChannels(): Set<C2SChannel<*>> = handlers.keys.toSet()

    /**
     * 把解碼後的封包交給這個頻道的處理。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param channel 頻道。
     * @param server 收到封包的伺服器。
     * @param player 送出封包的玩家。
     * @param value 解碼後的線路資料。
     * @return 有處理並已呼叫時為 `true`。
     */
    fun <T> dispatch(channel: C2SChannel<T>, server: MinecraftServer, player: ServerPlayer, value: T): Boolean {
        val handler = handlers[channel] ?: return false
        handler(server, player, value)
        return true
    }
}
