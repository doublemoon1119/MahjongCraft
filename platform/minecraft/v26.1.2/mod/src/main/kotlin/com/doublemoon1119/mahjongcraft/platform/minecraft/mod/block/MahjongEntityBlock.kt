package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
import net.minecraft.world.level.block.BaseEntityBlock
import net.minecraft.world.level.block.state.BlockState

/**
 * 本 mod 帶方塊實體的方塊的基底。
 *
 * - 右鍵互動覆寫原版的 `useWithoutItem`，原版只在主手右鍵時呼叫它。
 * - 各版本專屬的要求（例如方塊 codec）由這個類別處理。
 *
 * @param properties 原版方塊設定。
 */
abstract class MahjongEntityBlock(properties: Properties) : BaseEntityBlock(properties) {
    /** 這些方塊不從資料建立，codec 只回傳這個方塊本身。 */
    private val blockCodec: MapCodec<MahjongEntityBlock> = MapCodec.unit(this)

    final override fun codec(): MapCodec<out BaseEntityBlock> = blockCodec

    /** 鄰居改變時，含水的方塊排程水流更新。 */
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
        state.scheduleWaterTickIfWaterlogged(level, ticks, pos)
        return super.updateShape(state, level, ticks, pos, directionToNeighbour, neighbourPos, neighbourState, random)
    }

    /**
     * 伺服器上這一格變成其他方塊時呼叫。這一格有方塊實體時，方塊實體仍然存在，可以讀取資料。預設不做任何事。
     *
     * @param state 原本的方塊狀態。
     * @param world 所在世界。
     * @param pos 方塊位置。
     */
    open fun beforeReplaced(state: BlockState, world: ServerLevel, pos: BlockPos) = Unit
}
