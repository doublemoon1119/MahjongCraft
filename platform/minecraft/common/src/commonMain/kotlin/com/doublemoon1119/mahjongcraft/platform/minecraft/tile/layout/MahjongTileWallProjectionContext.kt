package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
/**
 * 將抽象牌牆 placement 投影到特定桌子的必要資料。
 *
 * @property controllerX 控制方塊 X 座標。
 * @property controllerY 控制方塊 Y 座標。
 * @property controllerZ 控制方塊 Z 座標。
 * @property tableFacing 桌子在世界中的朝向。
 * @property sideLayout 規則指定並依本局莊家解析的牌牆面與桌邊對應。
 * @property tileLayout 該規則的桌面牌位配置。
 * @property sideStacks 牌牆每面的墩數。
 */
data class MahjongTileWallProjectionContext(
    val controllerX: Int,
    val controllerY: Int,
    val controllerZ: Int,
    val tableFacing: MahjongTableFacing,
    val sideLayout: MahjongTileWallSideLayout,
    val tileLayout: TableTileLayoutProfile,
    val sideStacks: TileWallSideStacks,
) {
    /** 牌牆面數只由規則的側面對應決定。 */
    val sideCount: Int get() = sideLayout.sideCount

    init {
        require(sideStacks.sideCount == sideLayout.sideCount) {
            "The wall has ${sideStacks.sideCount} sides but the side layout places ${sideLayout.sideCount}"
        }
        MahjongTileTableLayout.requireWallFits(sideStacks.longest, tileLayout)
    }

    /**
     * 將 [placement] 投影成此桌的世界座標與朝向。
     *
     * @param placement 抽象牌牆格位。
     * @return 此桌中的世界座標與朝向。
     */
    fun project(placement: TileWallPlacement): MahjongTileWallPlacement = MahjongTileTableLayout.wallPlacement(
        controllerX = controllerX,
        controllerY = controllerY,
        controllerZ = controllerZ,
        tableFacing = tableFacing,
        sideLayout = sideLayout,
        tileLayout = tileLayout,
        sideStacks = sideStacks,
        placement = placement,
    )

    /**
     * 依牌牆位置建立讓位範圍。
     *
     * @param placements 牌牆在這一局剩下時間裡可能佔到的位置。
     * @return 此桌的讓位範圍。
     */
    fun clearance(placements: Collection<TileWallPlacement>): MahjongTableWallClearance = MahjongTileTableLayout.wallClearance(
        sideLayout = sideLayout,
        tileLayout = tileLayout,
        sideStacks = sideStacks,
        placements = placements,
    )
}
