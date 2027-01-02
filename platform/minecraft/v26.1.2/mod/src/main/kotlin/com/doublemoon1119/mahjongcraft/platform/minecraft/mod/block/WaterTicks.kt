package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import net.minecraft.core.BlockPos
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids

/**
 * 方塊含水時排程水流更新，讓周圍的水照常流動。沒有含水性質的方塊不做任何事。
 *
 * @param world 方塊所在世界。
 * @param ticks 排程更新的對象。
 * @param pos 方塊位置。
 */
internal fun BlockState.scheduleWaterTickIfWaterlogged(world: LevelReader, ticks: ScheduledTickAccess, pos: BlockPos) {
    if (getOptionalValue(BlockStateProperties.WATERLOGGED).orElse(false)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world))
}
