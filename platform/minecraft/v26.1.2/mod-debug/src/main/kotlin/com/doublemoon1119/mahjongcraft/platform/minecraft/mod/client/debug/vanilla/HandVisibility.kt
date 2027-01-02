package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

/** 是否畫出第一人稱的手，由 mixin 讀取。只在用戶端主執行緒使用。 */
object HandVisibility {
    /** 為 false 時不畫手與手上的物品。 */
    @JvmField
    var shown: Boolean = true
}
