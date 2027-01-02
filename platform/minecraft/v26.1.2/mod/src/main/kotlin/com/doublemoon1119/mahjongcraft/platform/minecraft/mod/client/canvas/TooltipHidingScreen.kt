package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

/** 可能有內容蓋住元件的畫面，這時元件的提示框不顯示。 */
interface TooltipHidingScreen {
    /** 目前是否不顯示元件的提示框。 */
    val areTooltipsHidden: Boolean
}
