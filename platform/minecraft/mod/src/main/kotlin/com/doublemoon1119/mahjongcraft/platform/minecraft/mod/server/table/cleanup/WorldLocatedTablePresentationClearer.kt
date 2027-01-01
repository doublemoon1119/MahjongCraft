package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 由位置解析世界後，以 [TablePresentationCleaner] 清除桌子的暫時呈現。
 *
 * - 先處理表演識別碼，世界無法解析或控制方塊屬於別張桌子時也一樣：桌子已消失時全部移除，否則修剪不屬於目前場次的識別碼。
 * - 世界無法解析時不移除載入中的實體，只記錄警告。
 * - 控制方塊已屬於別張桌子時不移除載入中的實體。桌子已消失時照常移除舊呈現。
 *
 * @property presentationCleaner 清除暫時性演出實體與慶祝特效。
 */
class WorldLocatedTablePresentationClearer(
    private val presentationCleaner: TablePresentationCleaner,
) : LocatedTablePresentationClearer {
    /** 記錄略過的清除與清除數量。 */
    private val logger = mahjongCraftLogger(WorldLocatedTablePresentationClearer::class)

    override fun clear(server: MinecraftServer, tableId: Uuid, location: TableLocation, tableGone: Boolean) {
        if (tableGone) presentationCleaner.removeVenue(tableId) else presentationCleaner.retireStale(tableId)
        val dimension = Identifier.tryParse(location.dimensionId)
        if (dimension == null) {
            logger.warn("Could not clear the presentation of table {}: invalid dimension {}", tableId, location.dimensionId)
            return
        }
        val world = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) ?: run {
            logger.warn("Could not clear the presentation of table {}: world is unavailable", tableId)
            return
        }
        val controllerPos = location.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos)
        if (table != null && table.tableId != tableId) {
            logger.debug("Skipped clearing the presentation of table {}: the controller belongs to another table", tableId)
            return
        }
        val removed = presentationCleaner.removeLoaded(world, tableId, controllerPos)
        logger.debug("Cleared the presentation of table {} entityCount={}", tableId, removed)
    }
}
