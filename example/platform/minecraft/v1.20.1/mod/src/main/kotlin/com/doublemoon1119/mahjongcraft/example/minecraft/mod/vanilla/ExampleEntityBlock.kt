package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult

/**
 * 範例帶方塊實體的方塊的基底。
 *
 * - 右鍵互動寫在新版 Minecraft 名稱的 [useWithoutItem]，這個版本的原版互動方法由這個類別轉接。
 * - 與新版相同，只處理主手的右鍵。
 * - 玩家手上的物品要自己處理右鍵時，[useWithoutItem] 回傳 PASS 讓物品接手。
 *
 * @param properties 原版方塊設定。
 */
abstract class ExampleEntityBlock(properties: Properties) : BaseEntityBlock(properties) {
    /**
     * 玩家以主手右鍵這個方塊時的處理。預設不處理。
     *
     * @param state 方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     * @param player 右鍵的玩家。
     * @param hit 命中的位置與面。
     * @return 互動結果。
     */
    protected open fun useWithoutItem(state: BlockState, world: Level, pos: BlockPos, player: Player, hit: BlockHitResult): InteractionResult = InteractionResult.PASS

    @Suppress("OVERRIDE_DEPRECATION")
    final override fun use(
        state: BlockState,
        world: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hit: BlockHitResult,
    ): InteractionResult = if (hand == InteractionHand.MAIN_HAND) useWithoutItem(state, world, pos, player, hit) else InteractionResult.PASS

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
