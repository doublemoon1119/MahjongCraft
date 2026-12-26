package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.GuobiaoMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.HongKongMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.SichuanMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.TaiwanMinecraftMahjongExtension

/** 隨 MahjongCraft 發布、一律啟用的 Minecraft 呈現 extension。 */
object BundledMinecraftMahjongExtensions {
    /** 依登記順序排列的內建規則呈現 extension。排在第三方 extension 之前登記。 */
    val all: List<MinecraftMahjongExtension> = listOf(
        RiichiMinecraftMahjongExtension,
        TaiwanMinecraftMahjongExtension,
        SichuanMinecraftMahjongExtension,
        GuobiaoMinecraftMahjongExtension,
        HongKongMinecraftMahjongExtension,
    )
}
