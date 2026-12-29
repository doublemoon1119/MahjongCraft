package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 以呼叫端給的世界、桌子 UUID 與控制方塊位置，找出或同步清除一張桌子在世界中的某一類實體。
 *
 * 實作只用這三項找實體，不經位置索引或目前伺服器解析世界，所以在兩者已解除時也能使用。各實作只處理自己負責的實體類型。
 */
@MahjongCraftPlatformApi
interface TableWorldEntityClearer {
    /**
     * 找出 [clearIn] 會移除的實體，不移除也不改動任何紀錄。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 與 [clearIn] 相同搜尋範圍與比對規則找到的實體。
     */
    fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity>

    /**
     * 清除 [world] 中屬於 [tableId]、在 [controllerPos] 附近的實體。預設移除 [findIn] 找到的實體，部分實作同時清除這張桌子的記憶體紀錄。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = findIn(world, tableId, controllerPos).onEach(Entity::discard).size
}
