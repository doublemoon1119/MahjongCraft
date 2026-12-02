@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TableOwnedPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.WinCelebrationEffectScheduler
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 集中清除指定麻將桌擁有的暫時性舞台與仍在執行的演出工作。
 *
 * @property winCelebrationEffectScheduler 取消該桌尚未完成的和牌演出工作。
 */
class TablePresentationCleaner(
    private val winCelebrationEffectScheduler: WinCelebrationEffectScheduler,
) : TableWorldEntityClearer {
    /**
     * 立即停止指定桌子的所有暫時性呈現，並回傳移除的世界實體數量。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = clearIn(world, tableId, controllerPos)

    /**
     * 與 [clear] 相同。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val presentations = world.getEntitiesOfClass(
            Entity::class.java,
            AABB(controllerPos).inflate(SEARCH_RADIUS),
        ) { entity -> (entity as? TableOwnedPresentationEntity)?.managedTableId == tableId }
        presentations.forEach(Entity::discard)
        winCelebrationEffectScheduler.cancel(tableId)
        return presentations.size
    }

    private companion object {
        /** 涵蓋桌面舞台與正常遊戲演出位移範圍的搜尋半徑。 */
        const val SEARCH_RADIUS: Double = 32.0
    }
}
