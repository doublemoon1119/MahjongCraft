package com.doublemoon1119.mahjongcraft.example.minecraft.mod.vanilla

import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput

/**
 * 範例方塊實體的基底：子類別在 [readData] 與 [writeData] 存讀自己的資料，各版本的原版存讀方法都交給它們。
 *
 * @param type 方塊實體類型。
 * @param pos 方塊實體所在位置。
 * @param state 建立時的方塊狀態。
 */
abstract class ExampleBlockEntity(type: BlockEntityType<*>, pos: BlockPos, state: BlockState) : BlockEntity(type, pos, state) {
    /**
     * 從方塊實體 NBT 還原自己的資料。
     *
     * @param nbt 要讀取的 NBT。
     */
    protected abstract fun readData(nbt: CompoundTag)

    /**
     * 把自己的資料寫入方塊實體 NBT。
     *
     * @param nbt 接收資料的 NBT。
     */
    protected abstract fun writeData(nbt: CompoundTag)

    @Suppress("DEPRECATION")
    final override fun loadAdditional(input: ValueInput) {
        super.loadAdditional(input)
        readData(input.read(ALL_FIELDS).orElseGet(::CompoundTag))
    }

    @Suppress("DEPRECATION")
    final override fun saveAdditional(output: ValueOutput) {
        super.saveAdditional(output)
        output.store(ALL_FIELDS, CompoundTag().also(::writeData))
    }

    /** 在方塊實體移除之前通知方塊，讓它還能讀取這裡的資料。 */
    final override fun preRemoveSideEffects(pos: BlockPos, state: BlockState) {
        super.preRemoveSideEffects(pos, state)
        (level as? ServerLevel)?.let { (state.block as? ExampleEntityBlock)?.beforeReplaced(state, it, pos) }
    }
}
