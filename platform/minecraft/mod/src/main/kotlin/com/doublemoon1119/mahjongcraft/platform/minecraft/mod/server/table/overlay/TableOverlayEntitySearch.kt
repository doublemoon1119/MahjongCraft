package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.RecheckedManagedEntity
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/** 找出桌子附近由該桌管理的顯示實體。只查詢桌子附近，再以桌子 UUID 精確篩選，不掃描整個維度。 */
internal object TableOverlayEntitySearch {
    /** 查詢的水平與垂直半徑（方塊）。 */
    private const val RADIUS = 4.0

    /**
     * 找出指定桌子的顯示實體，不分場次。
     *
     * @param type 實體類別。
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 屬於這張桌子的實體。
     */
    fun <E> find(type: Class<E>, world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<E> where E : Entity, E : RecheckedManagedEntity = world.getEntitiesOfClass(type, AABB(controllerPos).inflate(RADIUS)) { it.managedTableId == tableId }

    /**
     * 找出指定桌子這一場的顯示實體，並移除擁有者已不是場地目前場次的別場實體，見 [ManagedEntityOwnership.scopeToMatch]。
     *
     * @param type 實體類別。
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。
     * @param controllerPos 桌子控制方塊位置。
     * @param matchOf 讀取實體所屬的場次。
     * @return 屬於這一場的實體。
     */
    fun <E> findOfMatch(
        type: Class<E>,
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        controllerPos: BlockPos,
        matchOf: (E) -> Uuid?,
    ): List<E> where E : Entity, E : RecheckedManagedEntity = ManagedEntityOwnership.scopeToMatch(
        level = world,
        entities = find(type, world, tableId, controllerPos),
        tableId = tableId,
        matchId = matchId,
        matchOf = matchOf,
    )
}
