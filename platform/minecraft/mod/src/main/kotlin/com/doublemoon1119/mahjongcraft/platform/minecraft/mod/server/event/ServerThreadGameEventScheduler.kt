package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.event.GameEventScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.enqueueTickTask
import net.minecraft.server.MinecraftServer

/**
 * 將遊戲事件交付工作排入指定伺服器的主執行緒佇列。
 *
 * @property server 接收工作且執行交付的伺服器。
 */
internal class ServerThreadGameEventScheduler(
    private val server: MinecraftServer,
) : GameEventScheduler {
    /**
     * 一律建立新的 Minecraft 任務再送入佇列，避免在目前已是主執行緒時同步執行監聽者。
     *
     * @param task 要稍後在此 server 主執行緒執行的工作。
     */
    override fun enqueue(task: () -> Unit) {
        server.enqueueTickTask(task)
    }
}
