package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluids

/**
 * 範例帶方塊實體的方塊的基底。
 *
 * - 右鍵互動覆寫原版的 `useWithoutItem`。原版只在主手右鍵、而且玩家手上的物品沒有自己處理時呼叫它。
 * - 各版本專屬的要求（例如方塊 codec）由這個類別處理。
 *
 * @param properties 原版方塊設定。
 */
abstract class ExampleEntityBlock(properties: Properties) : BaseEntityBlock(properties) {
    /** 這些方塊不從資料建立，codec 只回傳這個方塊本身。 */
    private val blockCodec: MapCodec<ExampleEntityBlock> = MapCodec.unit(this)

    final override fun codec(): MapCodec<out BaseEntityBlock> = blockCodec

    /**
     * 鄰格改變後，這一格應有的方塊狀態。預設不變。含水的方塊另外由這個類別排程水流更新。
     *
     * @param state 目前的方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     * @return 新的方塊狀態。
     */
    protected open fun stateAfterNeighborChange(state: BlockState, world: LevelReader, pos: BlockPos): BlockState = state

    /**
     * 伺服器上這一格變成其他方塊時呼叫。這一格有方塊實體時，方塊實體仍然存在，可以讀取資料。預設不做任何事。
     *
     * @param state 原本的方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     */
    protected open fun beforeReplaced(state: BlockState, world: ServerLevel, pos: BlockPos) = Unit

    @Suppress("OVERRIDE_DEPRECATION")
    final override fun updateShape(
        state: BlockState,
        direction: Direction,
        neighborState: BlockState,
        world: LevelAccessor,
        pos: BlockPos,
        neighborPos: BlockPos,
    ): BlockState {
        if (state.isWaterlogged) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world))
        return stateAfterNeighborChange(state, world, pos)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    final override fun onRemove(
        state: BlockState,
        world: Level,
        pos: BlockPos,
        newState: BlockState,
        moved: Boolean,
    ) {
        if (state.block !== newState.block && world is ServerLevel) beforeReplaced(state, world, pos)
        super.onRemove(state, world, pos, newState, moved)
    }
}
