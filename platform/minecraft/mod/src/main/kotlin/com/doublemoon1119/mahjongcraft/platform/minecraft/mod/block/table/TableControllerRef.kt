package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table

import net.minecraft.core.BlockPos
import kotlin.uuid.Uuid

/**
 * 一張桌子的控制點。
 *
 * @property tableId 桌子 UUID。
 * @property pos 控制方塊位置。
 */
internal data class TableControllerRef(val tableId: Uuid, val pos: BlockPos)
