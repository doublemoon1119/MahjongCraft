package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/** 在伺服器主執行緒直接送出玩家回饋，不另啟協程，供已在主執行緒、需要當下送出的收尾使用。 */
fun interface ImmediatePlayerFeedback {
    /**
     * 以 [server] 解析玩家並立即送出回饋。只能在 [server] 的主執行緒呼叫。
     *
     * @param server 解析玩家的伺服器，由呼叫端擷取。
     * @param playerId 回饋目標玩家 UUID。玩家不在線時略過。
     * @param feedback 要呈現的一次性玩家回饋。
     */
    fun publishNow(server: MinecraftServer, playerId: Uuid, feedback: MinecraftPlayerFeedback)
}
