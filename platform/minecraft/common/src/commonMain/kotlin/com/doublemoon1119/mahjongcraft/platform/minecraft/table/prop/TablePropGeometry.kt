package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation

/**
 * 判斷桌面物件是否會占用桌面中央區域。
 *
 * @param tableLocation 麻將桌位置。
 * @param target 物件的世界中心位置。
 * @param dimensions 物件的占用尺寸。
 * @param tileSize 桌上牌的尺寸，中央區域的大小跟著牌河的位置改變。
 * @return 物件的水平占用範圍與中央區域相交時為 `true`。
 */
fun intersectsTablePropCenter(
    tableLocation: TableLocation,
    target: TablePropTarget,
    dimensions: TablePropDimensions,
    tileSize: MahjongTileSize,
): Boolean {
    val centerX = tableLocation.x + 0.5
    val centerZ = tableLocation.z + 0.5
    val half = TablePropPresentation.centerHalfExtent(tileSize)
    val bounds = TablePropBounds.of(target, dimensions)
    return bounds.maxX > centerX - half &&
        bounds.minX < centerX + half &&
        bounds.maxZ > centerZ - half &&
        bounds.minZ < centerZ + half
}
