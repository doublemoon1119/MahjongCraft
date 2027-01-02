package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.AbstractWidget

/**
 * 畫出元件。
 *
 * @param context 繪製環境。
 * @param mouseX 交給元件的滑鼠水平位置。
 * @param mouseY 交給元件的滑鼠垂直位置。
 * @param delta 這一幀的時間進度。
 */
internal fun AbstractWidget.render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
    val hidesTooltips = (Minecraft.getInstance().screen as? TooltipHidingScreen)?.areTooltipsHidden == true
    context.graphics.keepingTooltip(hidesTooltips) { extractRenderState(context.graphics, mouseX, mouseY, delta) }
}
