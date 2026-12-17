package com.doublemoon1119.mahjongcraft.platform.minecraft.extension

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanMinecraftMahjongExtension

/** 測試用：隨 MahjongCraft 發布的規則呈現 extension，依正式登記順序排列。 */
object BundledMinecraftTestExtensions {
    /** 依正式登記順序排列的內建規則呈現 extension。 */
    val all: List<MinecraftMahjongExtension> = listOf(RiichiMinecraftMahjongExtension, TaiwanMinecraftMahjongExtension)
}
