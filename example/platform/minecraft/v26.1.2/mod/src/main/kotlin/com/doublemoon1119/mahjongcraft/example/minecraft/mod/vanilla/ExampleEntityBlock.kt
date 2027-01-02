package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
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
    internal open fun beforeReplaced(state: BlockState, world: ServerLevel, pos: BlockPos) = Unit

    final override fun updateShape(
        state: BlockState,
        level: LevelReader,
        ticks: ScheduledTickAccess,
        pos: BlockPos,
        directionToNeighbour: Direction,
        neighbourPos: BlockPos,
        neighbourState: BlockState,
        random: RandomSource,
    ): BlockState {
        if (state.isWaterlogged) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level))
        return stateAfterNeighborChange(state, level, pos)
    }

    /** 這個版本的原版在移除方塊實體之後才呼叫，所以有方塊實體的位置改由 [ExampleBlockEntity] 在移除之前呼叫 [beforeReplaced]。 */
    final override fun affectNeighborsAfterRemoval(state: BlockState, level: ServerLevel, pos: BlockPos, movedByPiston: Boolean) {
        if (newBlockEntity(pos, state) == null) beforeReplaced(state, level, pos)
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston)
    }
}
