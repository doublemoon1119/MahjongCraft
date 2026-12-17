package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel

/** 找出一張桌子擺牌層中擋住擺牌的格子。 */
internal fun interface TableSpaceCellScanner {
    /**
     * 找出指定桌子擺牌層中擋住擺牌的格子。
     *
     * @param world 桌子所在世界。
     * @param controllerPos 控制方塊位置。
     * @return 擋住的格子。擺牌層有區塊未載入時為 null。
     */
    fun obstructedCells(world: ServerLevel, controllerPos: BlockPos): List<BlockPos>?
}
