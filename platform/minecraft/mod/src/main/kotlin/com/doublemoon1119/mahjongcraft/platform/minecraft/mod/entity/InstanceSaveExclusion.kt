package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 可以把單一實例排除在區塊保存之外的實體，型別本身照常保存。
 *
 * 用於借用正式型別的臨時實體（例如除錯預覽）：它們的清除排程只在記憶體中，停止時沒有下一個 tick 收尾，所以生成時就排除保存，
 * 不會在重開後殘留。正式生成的同型實體不受影響。
 */
@MahjongCraftInternalApi
interface InstanceSaveExclusion {
    /** 這個實例之後不隨區塊保存。 */
    fun excludeFromSave()
}
