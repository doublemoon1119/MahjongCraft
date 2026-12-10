@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import org.koin.core.context.GlobalContext

/**
 * 把世界裡的忙碌來源登記到 [TablePresentationBusyTracker]，都在伺服器主執行緒執行。
 *
 * - 實體（[TableBusySource]）成功進入世界時登記，離開世界時移除；包括執行期就緒之前的載入。
 * - 麻將桌控制點的方塊實體載入時登記。
 * - 每個 tick 結束時發布各維度的遊戲時間。
 * - [startSession] 在權威資料可用之後補登記所有已載入的實體與已載入的控制點，發布遊戲時間，然後標記登記完成。
 *
 * @property tracker 接收來源的註冊表。
 * @property tableLocations 開檔補登記控制點時用的牌桌位置。
 */
class TableBusySourceEvents(
    private val tracker: TablePresentationBusyTracker,
    private val tableLocations: TableLocationRegistry,
) {
    /**
     * 登記實體與方塊實體的載入、卸載，以及 tick 結束的遊戲時間發布。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        val collect = events.withEntryKind(WorldEntryKind.COLLECT)
        collect.onEntityLoad { entity, level -> (entity as? TableBusySource)?.let { tracker.registerSource(it, dimensionIdOf(level)) } }
        collect.onEntityUnload { entity, _ -> (entity as? TableBusySource)?.let(tracker::unregisterSource) }
        collect.onBlockEntityLoad { blockEntity, level ->
            MahjongTableLookup.of(blockEntity)?.let { table ->
                tracker.attachController(dimensionIdOf(level), blockEntity.blockPos.asLong(), table.controller.mahjongTableState)
            }
        }
        collect.onServerTickEnd(::publishGameTimes)
    }

    /**
     * 權威資料可用時補登記：發布遊戲時間，登記所有已載入的實體與已載入區塊裡的控制點，然後標記登記完成。
     *
     * @param server 目前的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        publishGameTimes(server)
        server.allLevels.forEach { level ->
            val dimensionId = dimensionIdOf(level)
            level.allEntities.forEach { entity -> (entity as? TableBusySource)?.let { tracker.registerSource(it, dimensionId) } }
        }
        val levels = server.allLevels.associateBy(::dimensionIdOf)
        tableLocations.snapshot().forEach { (tableId, entry) ->
            val location = entry.location
            val level = levels[location.dimensionId] ?: return@forEach
            val position = BlockPos(location.x, location.y, location.z)
            if (!level.isLoaded(position)) return@forEach
            val table = MahjongTableLookup.find(level, position, tableId) ?: return@forEach
            tracker.attachController(location.dimensionId, position.asLong(), table.controller.mahjongTableState)
        }
        tracker.markSeeded()
    }

    /**
     * 發布各維度目前的遊戲時間。
     *
     * @param server 目前的伺服器。
     */
    private fun publishGameTimes(server: MinecraftServer) {
        tracker.publishGameTimes(server.allLevels.associate { level -> dimensionIdOf(level) to level.gameTime })
    }

    companion object {
        /**
         * 世界的維度識別碼，與牌桌位置記錄的格式相同。
         *
         * @param level 世界。
         * @return 識別碼。
         */
        fun dimensionIdOf(level: Level): String = level.dimension().location().toString()

        /**
         * 伺服器端的實體來源狀態改變後重新發布。實體沒有登記或執行期已不存在時不做任何事。
         *
         * @param entity 狀態剛改變的實體。
         */
        fun refresh(entity: Entity) {
            val source = entity as? TableBusySource ?: return
            if (entity.level().isClientSide) return
            val server = entity.level().server ?: return
            GlobalContext.get().get<WorldRuntimeHolder>().findOwnedBy(server)?.services?.presentationBusyTracker?.refreshSource(source)
        }
    }
}
