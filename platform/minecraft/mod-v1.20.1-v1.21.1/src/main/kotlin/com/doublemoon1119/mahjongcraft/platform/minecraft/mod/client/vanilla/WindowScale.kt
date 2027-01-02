package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.platform.Window

/** 介面大小，一個介面座標單位佔畫面上幾個像素。 */
internal val Window.wholeGuiScale: Int get() = guiScale.toInt()
