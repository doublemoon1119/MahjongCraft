package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level

/**
 * [MahjongEntity] 的基底，讓實體以相同的寫法存讀自己的資料。
 *
 * 原版存讀方法使用的型別在不同 Minecraft 版本不同。實體改覆寫 [readSavedData] 與 [writeSavedData]，由這個類別轉接到原版方法。
 *
 * @param type 實體類型。
 * @param world 實體所屬世界。
 */
abstract class SavedEntity(type: EntityType<*>, world: Level) : Entity(type, world) {
    /**
     * 從實體 NBT 還原自己的資料。
     *
     * @param nbt 要讀取的 NBT。
     */
    protected abstract fun readSavedData(nbt: CompoundTag)

    /**
     * 把自己的資料寫入實體 NBT。
     *
     * @param nbt 接收資料的 NBT。
     */
    protected abstract fun writeSavedData(nbt: CompoundTag)

    final override fun readAdditionalSaveData(nbt: CompoundTag) = readSavedData(nbt)

    final override fun addAdditionalSaveData(nbt: CompoundTag) = writeSavedData(nbt)
}
