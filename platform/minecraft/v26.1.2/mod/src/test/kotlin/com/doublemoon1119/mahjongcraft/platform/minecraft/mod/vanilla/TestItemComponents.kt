package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.data.registries.VanillaRegistries

/** 讓測試可以建立原版物品。這個版本的物品在載入世界的資料後才有預設的資料元件。 */
internal object TestItemComponents {
    /** 整個測試行程只綁定一次。 */
    private val bound by lazy {
        MinecraftTestBootstrap.ensure()
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createLookup()).forEach { it.apply() }
    }

    /** 確認物品已有預設的資料元件。 */
    fun ensure() = bound
}
