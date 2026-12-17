package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTableStructureBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.playSpaceCells
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.MahjongTableSpace
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstruction
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel

/** 讀取世界中擺牌層的方塊，找出擋住擺牌的格子。 */
internal object TableSpaceObstructionScanner : TableSpaceCellScanner {
    /** 方塊座標換算 chunk 座標的位移量。 */
    private const val CHUNK_SHIFT: Int = 4

    /**
     * 找出指定桌子擺牌層中擋住擺牌的格子。
     *
     * @param world 桌子所在世界。
     * @param controllerPos 控制方塊位置。
     * @return 擋住的格子，依 [MahjongTableSpace.playSpaceHorizontalOffsets] 的順序。擺牌層有區塊未載入時為 null。
     */
    override fun obstructedCells(
        world: ServerLevel,
        controllerPos: BlockPos,
    ): List<BlockPos>? {
        val cells = MahjongTableSpace.playSpaceCells(controllerPos)
        if (cells.any { !world.chunkSource.hasChunk(it.x shr CHUNK_SHIFT, it.z shr CHUNK_SHIFT) }) return null
        val controller = controllerPos.immutable()
        return cells.filter { cell ->
            val state = world.getBlockState(cell)
            val owner = (state.block as? MahjongTableStructureBlock)?.mahjongTableControllerPos(world, cell, state)
            TableSpaceObstruction.isObstructing(
                isAir = state.isAir,
                hasFluid = !state.fluidState.isEmpty,
                owningController = owner?.immutable(),
                controller = controller,
            )
        }
    }
}
