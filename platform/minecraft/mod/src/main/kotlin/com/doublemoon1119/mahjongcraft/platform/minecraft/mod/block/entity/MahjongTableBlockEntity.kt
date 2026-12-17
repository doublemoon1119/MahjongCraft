package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.readNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.writeNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toMahjongTableFacing
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties

/**
 * 內建麻將桌的控制方塊實體，位於結構底層中央。
 *
 * @param type 麻將桌方塊實體型別。
 * @param pos 此方塊實體所在位置。
 * @param state 建立時的方塊狀態。
 */
class MahjongTableBlockEntity(
    type: BlockEntityType<out MahjongTableBlockEntity>,
    pos: BlockPos,
    state: BlockState,
) : MahjongBlockEntity(type, pos, state),
    MahjongTableController {
    /** 桌子 ID 與呈現時間軸，隨此方塊實體存讀檔。 */
    override val mahjongTableState: MahjongTableControllerState = MahjongTableControllerState(::setChanged)

    /** 由控制方塊狀態的水平朝向決定。 */
    override val mahjongTableFacing: MahjongTableFacing
        get() = blockState.getValue(BlockStateProperties.HORIZONTAL_FACING).toMahjongTableFacing()

    /**
     * 從方塊實體 NBT 還原麻將桌狀態。
     *
     * @param nbt 要讀取的 NBT 欄位。
     */
    override fun readData(nbt: CompoundTag) {
        mahjongTableState.readNbt(nbt)
    }

    /**
     * 把麻將桌狀態寫入方塊實體 NBT。
     *
     * @param nbt 接收序列化欄位的 NBT。
     */
    override fun writeData(nbt: CompoundTag) {
        mahjongTableState.writeNbt(nbt)
    }
}
