package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.uuid.Uuid

/**
 * 對局所在的麻將桌在世界中的位置。
 *
 * @property controllerPos 桌子的控制方塊。
 * @property facing 桌子的朝向。
 */
internal data class MouseModeTable(val controllerPos: BlockPos, val facing: MahjongTableFacing) {
    /** 桌面中央。 */
    val tabletop: Vec3 = MahjongTileTableLayout.tableStatusPlacement(controllerPos.x, controllerPos.y, controllerPos.z).let { Vec3(it.x, it.y, it.z) }

    /** 從桌上的東西找出麻將桌。 */
    companion object {
        /** 控制方塊離桌上的牌最遠幾格，水平方向。 */
        private const val HORIZONTAL_SEARCH = 2

        /** 控制方塊離桌上的牌最遠幾格，垂直方向。 */
        private const val VERTICAL_SEARCH = 2

        /** 半格，局況面板在控制方塊的上緣，往下半格就在方塊裡。 */
        private const val HALF_BLOCK = 0.5

        /**
         * 找出對局所在的麻將桌。
         *
         * 桌面中央的局況面板整場對局都在桌上，但第一局要到發完牌才出現，在那之前以桌上的牌找到下面的麻將桌。
         *
         * @param level 用戶端的世界。
         * @param tableId 牌桌識別碼。
         * @return 麻將桌。桌上還沒有東西，或桌子不在已載入的範圍內時為 null。
         */
        fun find(level: ClientLevel, tableId: Uuid): MouseModeTable? {
            val tiles = mutableListOf<Vec3>()
            level.entitiesForRendering().forEach { entity ->
                when {
                    entity is MahjongTableStatusEntity && entity.managedTableId == tableId -> {
                        return MouseModeTable(BlockPos.containing(entity.x, entity.y - HALF_BLOCK, entity.z), entity.tableFacing)
                    }

                    entity is MahjongTileEntity && entity.managedTableId == tableId -> tiles += entity.position()
                }
            }
            if (tiles.isEmpty()) return null
            val center = tiles.reduce(Vec3::add).scale(1.0 / tiles.size)
            val around = BlockPos.containing(center)
            val nearby = BlockPos.betweenClosed(
                around.offset(-HORIZONTAL_SEARCH, -VERTICAL_SEARCH, -HORIZONTAL_SEARCH),
                around.offset(HORIZONTAL_SEARCH, VERTICAL_SEARCH, HORIZONTAL_SEARCH),
            ).mapNotNull { MahjongTableLookup.find(level, it) }
            return nearest(nearby.map { MouseModeTable(it.pos, it.facing) }, center)
        }

        /**
         * 牌放在哪張桌子上。緊鄰的桌子也可能在搜尋範圍內，牌離自己的桌子中心最近。
         *
         * @param tables 附近的桌子。
         * @param tiles 牌的中心。
         * @return 牌下方的桌子。沒有桌子時為 null。
         */
        internal fun nearest(tables: List<MouseModeTable>, tiles: Vec3): MouseModeTable? = tables.minByOrNull { table ->
            max(abs(table.tabletop.x - tiles.x), abs(table.tabletop.z - tiles.z)) + abs(table.tabletop.y - tiles.y)
        }
    }
}
