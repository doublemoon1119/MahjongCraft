package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.dimensionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 一張桌子在世界中的所有實體：以呼叫端給的世界、桌子 UUID 與控制方塊位置清除，不經位置索引或目前伺服器解析世界。
 *
 * 同 UUID 桌子的過期副本：被移除的控制點的 UUID 在位置索引中指向另一個位置（另一個維度或座標），只有複製類工具會造成。
 * 過期副本的清除（[clearStaleCopy]）只動實體，不碰目前登記的那張桌子：
 *
 * - 只移除在過期副本附近找到、而目前那張桌子的同一種搜尋找不到的實體；兩邊都找得到的實體分不出擁有者，保留。
 *   目前那張桌子在別的維度時不排除。
 * - 不改動任何記憶體紀錄（表演識別碼、慶祝排程、桌面物件的場景與失敗紀錄），這些屬於目前那張桌子。
 *
 * @property clearers 每一種桌上實體的搜尋與清除。
 */
@MahjongCraftPlatformApi
class TableWorldEntities(private val clearers: List<TableWorldEntityClearer>) {
    /**
     * 清除一張桌子在世界中的所有實體，以及各實作連帶清除的記憶體紀錄。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    fun clear(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = clearers.sumOf { it.clearIn(world, tableId, controllerPos) }

    /**
     * 判斷被移除的控制點是不是過期副本。
     *
     * @param world 被移除的控制點所在世界。
     * @param removedPos 被移除的控制方塊位置。
     * @param current 位置索引中這個 UUID 目前的位置。沒有登記時為 null。
     * @return 是過期副本時為目前那張桌子的位置；不是時為 null。
     */
    fun currentElsewhere(world: ServerLevel, removedPos: BlockPos, current: TableLocation?): TableLocation? = current?.takeIf { it != world.toTableLocation(removedPos) }

    /**
     * 清除過期副本的實體。
     *
     * @param world 過期副本所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param removedPos 被移除的過期副本控制方塊位置。
     * @param current 位置索引中目前那張桌子的位置。
     * @return 移除的實體數量。
     */
    fun clearStaleCopy(world: ServerLevel, tableId: Uuid, removedPos: BlockPos, current: TableLocation): Int {
        val removed = findStaleCopyEntities(world, tableId, removedPos, current)
        removed.forEach(Entity::discard)
        return removed.size
    }

    /**
     * 找出 [clearStaleCopy] 會移除的實體。
     *
     * @param world 過期副本所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param removedPos 被移除的過期副本控制方塊位置。
     * @param current 位置索引中目前那張桌子的位置。
     * @return 只屬於過期副本的實體。
     */
    internal fun findStaleCopyEntities(world: ServerLevel, tableId: Uuid, removedPos: BlockPos, current: TableLocation): List<Entity> {
        val candidates = clearers.flatMap { it.findIn(world, tableId, removedPos) }.distinct()
        if (current.dimensionId != world.dimensionId) return candidates
        val currentPos = current.toBlockPos()
        val kept = clearers.flatMapTo(HashSet()) { it.findIn(world, tableId, currentPos) }
        return candidates.filterNot(kept::contains)
    }
}
