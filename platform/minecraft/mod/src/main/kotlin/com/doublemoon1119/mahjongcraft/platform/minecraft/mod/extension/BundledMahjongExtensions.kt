package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.extension.SichuanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension

/** 隨 MahjongCraft 發布、一律啟用的規則 extension。 */
object BundledMahjongExtensions {
    /** 依登記順序排列的內建規則 extension。排在第三方 extension 之前登記。 */
    val all: List<MahjongExtension> = listOf(RiichiMahjongExtension, TaiwanMahjongExtension, SichuanMahjongExtension, GuobiaoMahjongExtension, HongKongMahjongExtension)
}
