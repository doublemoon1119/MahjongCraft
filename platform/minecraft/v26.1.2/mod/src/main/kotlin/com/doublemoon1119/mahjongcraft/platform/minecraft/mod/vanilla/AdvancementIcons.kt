package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.advancements.DisplayInfo
import net.minecraft.world.item.ItemStack

/** 進度的圖示物品。 */
val DisplayInfo.iconStack: ItemStack get() = icon.create()
