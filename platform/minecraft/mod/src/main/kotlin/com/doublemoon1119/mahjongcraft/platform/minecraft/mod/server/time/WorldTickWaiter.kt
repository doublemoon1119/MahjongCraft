package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import kotlin.coroutines.resume

/**
 * 依指定世界的實際遊戲 tick 等待，不把 tick 換算成真實毫秒，也不依賴背景計時器。
 *
 * 每次伺服器 tick 都重新讀取目標世界的 [ServerLevel.getGameTime]。伺服器落後、世界暫停或切換時，等待
 * 不會誤提前。伺服器停止時所有等待中的協程會被取消，之後新的等待也立即取消。
 */
class WorldTickWaiter {
    /** 尚待指定世界時間到達的等待項目。 */
    private val pending = WorldTickWaitQueue<ServerLevel>()

    /**
     * 在開啟的存檔登記世界 tick 與 stopping 回呼。每次開啟存檔時在那一次的事件登記呼叫一次。
     *
     * @param events 這個存檔的伺服器事件登記。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd(::onEndServerTick)
        events.onServerStopping { stop() }
    }

    /**
     * 等待 [world] 的遊戲時間到達 [targetWorldTime]。
     *
     * 呼叫端必須在伺服器主執行緒建立等待。tick 回呼同樣在主執行緒執行，因此不會與登記流程交錯。
     *
     * @param world 要觀察遊戲時間的世界。
     * @param targetWorldTime 要到達的絕對世界 tick。
     * @throws CancellationException 伺服器已開始停止。
     */
    suspend fun await(world: ServerLevel, targetWorldTime: Long) {
        check(world.server.isSameThread) { "World tick waits must be registered on the server thread" }
        if (world.gameTime >= targetWorldTime) return
        suspendCancellableCoroutine { continuation ->
            val handle = pending.register(
                key = world,
                targetTick = targetWorldTime,
                onReady = { if (continuation.isActive) continuation.resume(Unit) },
                onCancelled = { cancelStopping(continuation) },
            )
            if (handle == null) {
                cancelStopping(continuation)
            } else {
                continuation.invokeOnCancellation { handle.dispose() }
            }
        }
    }

    /**
     * 在伺服器主執行緒交付各世界已到期的等待。
     *
     * @param server 結束一個 tick 的伺服器。
     */
    private fun onEndServerTick(server: MinecraftServer) {
        server.allLevels.forEach { world ->
            pending.pollReady(world, world.gameTime).forEach { complete -> complete() }
        }
    }

    /**
     * 伺服器停止時取消全部等待並不再接受新的等待，不交付尚未到期的完成回呼。
     */
    private fun stop() {
        pending.close().forEach { cancel -> cancel() }
    }

    /**
     * 以伺服器停止為原因取消一筆等待。
     *
     * @param continuation 等待中的協程。
     */
    private fun cancelStopping(continuation: CancellableContinuation<Unit>) {
        if (continuation.isActive) continuation.cancel(CancellationException("Minecraft server is stopping"))
    }
}
