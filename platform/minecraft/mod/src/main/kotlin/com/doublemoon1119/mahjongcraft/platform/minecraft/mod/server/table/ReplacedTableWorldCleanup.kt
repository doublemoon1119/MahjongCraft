@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 停止期間麻將桌被直接替換時，只清除這張桌子在世界中的實體。
 *
 * - 不登記位置、不排入權威清理，也不發送任何結果；權威狀態留給下一次開啟的桌位驗證收斂（需要位置索引仍有這張桌子，
 *   並載入它所在的區塊）。
 * - 直接使用呼叫端給的世界、桌子 UUID 與控制點，不經位置索引或目前伺服器：停止收尾會先解除位置索引、再清空伺服器，
 *   這裡被呼叫時兩者都可能已解除。
 *
 * @property clearers 各種桌上實體的清除。
 */
@MahjongCraftInternalApi
class ReplacedTableWorldCleanup(private val clearers: List<TableWorldEntityClearer>) {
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
        val removed = clearers.sumOf { it.clearIn(world, tableId, controllerPos) }
        logger.debug("Cleared {} world entities of Mahjong table {} replaced while the world was stopping", removed, tableId)
        return removed
    }
}
