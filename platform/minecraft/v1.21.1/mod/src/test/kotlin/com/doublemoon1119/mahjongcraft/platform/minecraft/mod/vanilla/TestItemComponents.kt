package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap

/** 讓測試可以建立原版物品。這個版本啟動登記表後，物品就有預設的資料元件。 */
internal object TestItemComponents {
    /** 確認物品已有預設的資料元件。 */
    fun ensure() = MinecraftTestBootstrap.ensure()
}
