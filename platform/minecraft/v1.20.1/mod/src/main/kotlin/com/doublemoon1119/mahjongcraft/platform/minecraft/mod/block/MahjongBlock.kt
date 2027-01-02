package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.EmptyBlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.pathfinder.PathComputationType
import net.minecraft.world.phys.BlockHitResult

/**
 * 本 mod 一般方塊的基底。
 *
 * - 右鍵互動與找路以新版 Minecraft 的 [useWithoutItem] 與 [isPathfindable] 撰寫。
 * - 這個版本的原版互動方法，與版本專屬的要求（例如方塊 codec），由這個類別處理。
 * - 與新版相同，只處理主手的右鍵。
 *
 * @param properties 原版方塊設定。
 */
abstract class MahjongBlock(properties: Properties) : Block(properties) {
    /**
     * 玩家以主手右鍵這個方塊時的處理，名稱與新版 Minecraft 相同。預設不處理。
     *
     * @param state 方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     * @param player 右鍵的玩家。
     * @param hit 命中的位置與面。
     * @return 互動結果。
     */
    protected open fun useWithoutItem(state: BlockState, world: Level, pos: BlockPos, player: Player, hit: BlockHitResult): InteractionResult = InteractionResult.PASS

    /**
     * 生物找路時能不能穿過這個方塊，參數與新版 Minecraft 相同。預設依原版的判斷。
     *
     * @param state 方塊狀態。
     * @param type 找路的方式，例如在陸地上走。
     * @return 可以穿過時為 true。
     */
    @Suppress("DEPRECATION")
    protected open fun isPathfindable(state: BlockState, type: PathComputationType): Boolean = when (type) {
        // 原版從世界讀取這一格的流體，和方塊自己的流體相同。
        PathComputationType.WATER -> state.fluidState.`is`(FluidTags.WATER)
        else -> super.isPathfindable(state, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, type)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    final override fun isPathfindable(state: BlockState, world: BlockGetter, pos: BlockPos, type: PathComputationType): Boolean = isPathfindable(state, type)

    @Suppress("OVERRIDE_DEPRECATION")
    final override fun use(
        state: BlockState,
        world: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hit: BlockHitResult,
    ): InteractionResult = if (hand == InteractionHand.MAIN_HAND) useWithoutItem(state, world, pos, player, hit) else InteractionResult.PASS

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
