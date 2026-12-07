package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import net.minecraft.server.MinecraftServer
import net.minecraft.server.TickTask

/**
 * 以 Minecraft 伺服器實作的 [PresentationServerThread]。
 *
 * - [post] 以伺服器目前的 tick 編號排入 `TickTask`，在下一次處理伺服器工作時執行。
 * - [execute] 交給伺服器的 `execute`：已在伺服器執行緒時直接執行。
 *
 * @property server 擷取的伺服器。
 */
class MinecraftPresentationServerThread(val server: MinecraftServer) : PresentationServerThread {
    override val isCurrentThread: Boolean get() = server.isSameThread

    override fun post(task: Runnable) {
        server.tell(TickTask(server.tickCount, task))
    }

    override fun execute(task: Runnable) {
        server.execute(task)
    }

    override fun toString(): String = server.toString()
}
