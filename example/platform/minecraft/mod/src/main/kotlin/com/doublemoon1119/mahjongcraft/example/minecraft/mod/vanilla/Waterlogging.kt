package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties

/** 是否為含水的方塊狀態。沒有含水屬性的方塊一律為 false。 */
internal val BlockState.isWaterlogged: Boolean get() = hasProperty(BlockStateProperties.WATERLOGGED) && getValue(BlockStateProperties.WATERLOGGED)
