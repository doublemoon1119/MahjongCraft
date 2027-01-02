package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.TagSavedData
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.saveddata.SavedData

/**
 * 本 mod 存在世界中的資料的基底：子類別在 [writeData] 寫出要保存的內容，這個版本由存檔資料管理器的編碼方式呼叫它。
 */
abstract class MahjongSavedData :
    SavedData(),
    TagSavedData {
    /**
     * 把要保存的內容寫進世界提供的容器。
     *
     * @param nbt 世界提供的保存容器。
     * @return 寫入後的容器。
     */
    abstract override fun writeData(nbt: CompoundTag): CompoundTag
}
