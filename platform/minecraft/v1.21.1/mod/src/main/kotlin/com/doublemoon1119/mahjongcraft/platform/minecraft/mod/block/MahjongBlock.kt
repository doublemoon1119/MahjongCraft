package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState

/**
 * 本 mod 一般方塊的基底。
 *
 * - 右鍵互動覆寫原版的 `useWithoutItem`，原版只在主手右鍵時呼叫它。
 * - 各版本專屬的要求（例如方塊 codec）由這個類別處理。
 *
 * @param properties 原版方塊設定。
 */
abstract class MahjongBlock(properties: Properties) : Block(properties) {
    /** 這些方塊不從資料建立，codec 只回傳這個方塊本身。 */
    private val blockCodec: MapCodec<MahjongBlock> = MapCodec.unit(this)

    final override fun codec(): MapCodec<out Block> = blockCodec

    /** 鄰居改變時，含水的方塊排程水流更新。 */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    final override fun updateShape(
        state: BlockState,
        direction: Direction,
        neighborState: BlockState,
        world: LevelAccessor,
        pos: BlockPos,
        neighborPos: BlockPos,
    ): BlockState {
        state.scheduleWaterTickIfWaterlogged(world, pos)
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos)
    }
}
