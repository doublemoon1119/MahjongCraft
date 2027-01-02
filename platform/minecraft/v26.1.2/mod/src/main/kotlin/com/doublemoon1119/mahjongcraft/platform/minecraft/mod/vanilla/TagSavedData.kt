package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.nbt.CompoundTag

/** 以 NBT 容器保存內容的世界資料。 */
interface TagSavedData {
    /**
     * 把要保存的內容寫進容器。
     *
     * @param nbt 接收內容的容器。
     * @return 寫入後的容器。
     */
    fun writeData(nbt: CompoundTag): CompoundTag
}
