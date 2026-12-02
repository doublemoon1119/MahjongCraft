package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 以呼叫端給的世界、桌子 UUID 與控制方塊位置，同步清除一張桌子在世界中的某一類實體。
 *
 * 實作只用這三項找實體，不經位置索引或目前伺服器解析世界，所以在兩者已解除時也能使用。各實作只清除自己負責的實體類型。
 */
@MahjongCraftInternalApi
fun interface TableWorldEntityClearer {
    /**
     * 清除 [world] 中屬於 [tableId]、在 [controllerPos] 附近的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int
}
