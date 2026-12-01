package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import net.minecraft.world.InteractionResult

/**
 * 把載入器的伺服器事件轉送到目前發布的執行環境的 [WorldServerEvents]。
 *
 * - [install] 在 mod 初始化時呼叫一次，對每種事件向載入器註冊一個監聽器。
 * - 每次觸發都以事件提供的伺服器呼叫 [WorldRuntimeHolder.find]。
 * - 沒有執行環境時：一般事件忽略，破壞方塊之前回傳允許，互動實體回傳 [InteractionResult.PASS]。
 * - 轉送 stopped 後，即使監聽器拋出例外，也撤除收到這次事件的執行環境，例外照常往外傳；其間若已發布新的執行環境，保留新的。
 * - 伺服器即將啟動與指令登記不經這裡轉送。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
@MahjongCraftInternalApi
class WorldEventRouter(private val holder: WorldRuntimeHolder) {
    /**
     * 向載入器註冊轉送用的監聽器。
     *
     * @param events 載入器的伺服器事件。
     */
    fun install(events: ServerEvents) {
        events.onServerStarted { server -> holder.find(server)?.events?.fireStarted(server) }
        events.onServerStopping { server -> holder.find(server)?.events?.fireStopping(server) }
        events.onServerStopped { server ->
            val runtime = holder.find(server) ?: return@onServerStopped
            try {
                runtime.events.fireStopped(server)
            } finally {
                holder.clear(runtime)
            }
        }
        events.onServerTickStart { server -> holder.find(server)?.events?.fireTickStart(server) }
        events.onServerTickEnd { server -> holder.find(server)?.events?.fireTickEnd(server) }
        events.onPlayerJoin { player -> holder.find(player.server)?.events?.firePlayerJoin(player) }
        events.onPlayerDisconnect { player -> holder.find(player.server)?.events?.firePlayerDisconnect(player) }
        events.onChunkLoad { level, chunk -> holder.find(level.server)?.events?.fireChunkLoad(level, chunk) }
        events.onChunkUnload { level, chunk -> holder.find(level.server)?.events?.fireChunkUnload(level, chunk) }
        events.onEntityLoad { entity, level -> holder.find(level.server)?.events?.fireEntityLoad(entity, level) }
        events.onEntityUnload { entity, level -> holder.find(level.server)?.events?.fireEntityUnload(entity, level) }
        events.onBlockEntityLoad { blockEntity, level -> holder.find(level.server)?.events?.fireBlockEntityLoad(blockEntity, level) }
        events.onStartTracking { entity, player -> holder.find(player.server)?.events?.fireStartTracking(entity, player) }
        events.onStopTracking { entity, player -> holder.find(player.server)?.events?.fireStopTracking(entity, player) }
        events.onBeforePlayerBreakBlock { level, player, pos, state ->
            holder.find(level.server)?.events?.fireBeforePlayerBreakBlock(level, player, pos, state) ?: true
        }
        events.onAfterPlayerBreakBlock { level, player, pos, state, blockEntity ->
            holder.find(level.server)?.events?.fireAfterPlayerBreakBlock(level, player, pos, state, blockEntity)
        }
        events.onPlayerUseEntity { player, level, hand, entity ->
            holder.find(level.server)?.events?.firePlayerUseEntity(player, level, hand, entity) ?: InteractionResult.PASS
        }
    }
}
