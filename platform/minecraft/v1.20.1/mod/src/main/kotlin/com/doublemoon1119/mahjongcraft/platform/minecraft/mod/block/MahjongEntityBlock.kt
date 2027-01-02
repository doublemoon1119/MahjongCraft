package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult

/**
 * 本 mod 帶方塊實體的方塊的基底。
 *
 * - 右鍵互動以新版 Minecraft 的 [useWithoutItem] 撰寫。
 * - 這個版本的原版互動方法，與版本專屬的要求（例如方塊 codec），由這個類別處理。
 * - 與新版相同，只處理主手的右鍵。
 *
 * @param properties 原版方塊設定。
 */
abstract class MahjongEntityBlock(properties: Properties) : BaseEntityBlock(properties) {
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

    /**
     * 伺服器上這一格變成其他方塊時呼叫。這一格有方塊實體時，方塊實體仍然存在，可以讀取資料。預設不做任何事。
     *
     * @param state 原本的方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     */
    protected open fun beforeReplaced(state: BlockState, world: ServerLevel, pos: BlockPos) = Unit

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
