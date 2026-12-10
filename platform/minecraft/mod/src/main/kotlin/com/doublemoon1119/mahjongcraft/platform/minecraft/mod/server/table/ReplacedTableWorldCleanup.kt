@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationEntry
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 停止期間麻將桌被直接替換時，只清除這張桌子在世界中的實體。
 *
 * - 不登記位置、不排入權威清理，也不發送任何結果；權威狀態留給下一次開啟的桌位驗證收斂（需要位置索引仍有這張桌子，
 *   並載入它所在的區塊）。
 * - 清除直接使用呼叫端給的世界、桌子 UUID 與控制點，不經目前伺服器：停止收尾會清空伺服器，這裡被呼叫時可能已解除。
 * - 同 UUID 的另一張桌子已登記在別處時，被移除的是過期副本：只做 [TableWorldEntities.clearStaleCopy]。
 * - 判斷用 [locations] 提供的位置索引：解除位置索引之前是即時索引，之後是解除當下的快照。沒有可用的索引時無法判斷，
 *   不做任何清除。
 *
 * @property entities 清除桌子在世界中的實體。
 * @property locations 停止期間可用的位置索引。沒有可用的索引時為 null。
 */
@MahjongCraftInternalApi
class ReplacedTableWorldCleanup(
    private val entities: TableWorldEntities,
    private val locations: () -> Map<Uuid, TableLocationEntry>?,
) {
    /** 記錄清除結果。 */
    private val logger = mahjongCraftLogger(ReplacedTableWorldCleanup::class)

    /**
     * 清除一張被替換的桌子在世界中的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    fun clear(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val index = locations()
        if (index == null) {
            logger.warn("Skipped clearing Mahjong table {} replaced while the world was stopping: no table location index is available", tableId)
            return 0
        }
        entities.currentElsewhere(world, controllerPos, index[tableId]?.location)?.let { current ->
            val removed = entities.clearStaleCopy(world, tableId, controllerPos, current)
            logger.info("Cleared {} world entities of a stale copy of Mahjong table {} replaced while the world was stopping; the table is at {}", removed, tableId, current)
            return removed
        }
        val removed = entities.clear(world, tableId, controllerPos)
        logger.debug("Cleared {} world entities of Mahjong table {} replaced while the world was stopping", removed, tableId)
        return removed
    }
}
