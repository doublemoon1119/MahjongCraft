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
 * - 清除讓桌子目前的表演識別碼無效，清不到的舊表演（例如所在區塊沒有載入）之後也不再顯示。
 * - 已經讓識別碼無效的呼叫端以 [removeLoaded] 只移除載入中的實體，不再讓之後取得的識別碼無效。
 *
 * @property winCelebrationEffectScheduler 取消該桌尚未完成的和牌演出工作。
 * @property activeTablePresentations 各張桌子目前的表演識別碼。
 */
class TablePresentationCleaner(
    private val winCelebrationEffectScheduler: WinCelebrationEffectScheduler,
    private val activeTablePresentations: ActiveTablePresentations,
) : TableWorldEntityClearer {
    /**
     * 讓桌子目前的表演識別碼無效。不需要世界與位置。
     *
     * @param tableId 目標桌子 UUID。
     */
    fun invalidate(tableId: Uuid) {
        activeTablePresentations.invalidate(tableId)
    }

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
        invalidate(tableId)
        return removeLoaded(world, tableId, controllerPos)
    }

    /**
     * 只移除載入中的暫時呈現實體並取消演出工作，不讓表演識別碼無效。呼叫端已經以 [invalidate] 讓識別碼無效。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    fun removeLoaded(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val presentations = world.getEntitiesOfClass(
            Entity::class.java,
            AABB(controllerPos).inflate(SEARCH_RADIUS),
        ) { entity -> (entity as? TableOwnedPresentationEntity)?.managedTableId == tableId }
        presentations.forEach(Entity::discard)
        winCelebrationEffectScheduler.cancel(tableId)
        return presentations.size
    }

    /** [removeLoaded] 的搜尋範圍。 */
    companion object {
        /** 涵蓋桌面舞台與正常遊戲演出位移範圍的搜尋半徑。 */
        const val SEARCH_RADIUS: Double = 32.0
    }
}
