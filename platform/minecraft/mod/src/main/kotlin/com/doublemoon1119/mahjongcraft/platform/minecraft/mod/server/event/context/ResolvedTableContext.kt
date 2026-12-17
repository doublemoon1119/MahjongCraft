package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 已確認身分的桌子及其世界位置。
 *
 * @property world 桌子所在世界。
 * @property location 索引中記錄的桌子位置。
 * @property facing 桌子的水平朝向。
 * @property tableState 身分與請求識別碼相符的麻將桌狀態。
 */
data class ResolvedTableContext(
    val world: ServerLevel,
    val location: TableLocation,
    val facing: MahjongTableFacing,
    val tableState: MahjongTableControllerState,
) {
    /**
     * 以邏輯牌識別碼查詢桌子所在世界中屬於 [matchId] 這一場的牌實體，見 [ManagedTileEntityIds.find]。別場的牌視為不存在。
     *
     * @param tileId 邏輯牌識別碼。
     * @param matchId 請求所屬的場次。
     * @return 對應的麻將牌實體。不存在、實體類型不符或屬於別場時為 null。
     */
    fun findTile(tileId: Uuid, matchId: Uuid): MahjongTileEntity? = ManagedTileEntityIds.find(world, matchId, tileId)
}
