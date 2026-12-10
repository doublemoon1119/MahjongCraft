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
 * - 桌子確定消失時（[clear]、[clearIn]）移除桌子的全部表演識別碼，清不到的舊表演（例如所在區塊沒有載入）之後也不再顯示。
 * - 場地仍在時以 [retireStale] 只修剪不屬於目前場次的識別碼；舊場的表演在換場時已經無效，目前這一場的表演不受影響。
 * - 已經處理識別碼的呼叫端以 [removeLoaded] 只移除載入中的實體。
 *
 * @property winCelebrationEffectScheduler 取消該桌尚未完成的和牌演出工作。
 * @property activeTablePresentations 各張桌子目前的表演識別碼。
 */
class TablePresentationCleaner(
    private val winCelebrationEffectScheduler: WinCelebrationEffectScheduler,
    private val activeTablePresentations: ActiveTablePresentations,
) : TableWorldEntityClearer {
    /**
     * 修剪桌子不屬於場地目前場次的表演識別碼。不需要世界與位置。
     *
     * @param tableId 目標桌子 UUID。
     */
    fun retireStale(tableId: Uuid) {
        activeTablePresentations.prune(tableId)
    }

    /**
     * 讓 [matchId] 這一場目前的表演識別碼無效，例如重建進行中對局的桌面。不需要世界與位置。
     *
     * @param tableId 目標桌子 UUID。
     * @param matchId 場次。
     */
    fun invalidateMatch(tableId: Uuid, matchId: Uuid) {
        activeTablePresentations.invalidate(tableId, matchId)
    }

    /**
     * 移除桌子的全部表演識別碼。只在桌子確定消失時呼叫。不需要世界與位置。
     *
     * @param tableId 目標桌子 UUID。
     */
    fun removeVenue(tableId: Uuid) {
        activeTablePresentations.removeVenue(tableId)
    }

    /**
     * 桌子確定消失時立即停止它的所有暫時性呈現，並回傳移除的世界實體數量。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    fun clear(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = clearIn(world, tableId, controllerPos)

    /** 見 [TableWorldEntityClearer.findIn]。搜尋範圍為 [SEARCH_RADIUS]，以實體碰撞箱與範圍相交判斷。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = world.getEntitiesOfClass(
        Entity::class.java,
        AABB(controllerPos).inflate(SEARCH_RADIUS),
    ) { entity -> (entity as? TableOwnedPresentationEntity)?.managedTableId == tableId }

    /**
     * 與 [clear] 相同。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        removeVenue(tableId)
        return removeLoaded(world, tableId, controllerPos)
    }

    /**
     * 只移除載入中的暫時呈現實體並取消演出工作，不動表演識別碼。
     *
     * @param world 搜尋暫時呈現實體的伺服器世界。
     * @param tableId 目標桌子 UUID。
     * @param controllerPos 桌子 controller 方塊位置。
     * @return 實際移除的 entity 數量。
     */
    fun removeLoaded(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val presentations = findIn(world, tableId, controllerPos)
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
