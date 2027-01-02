package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * 執行 [draw]，需要時捨棄期間排入的提示框，保留先前已經排入的。
 *
 * @param hidden 是否捨棄期間排入的提示框。
 * @param draw 繪製的內容。
 */
internal fun GuiGraphicsExtractor.keepingTooltip(hidden: Boolean, draw: () -> Unit) {
    val earlier = deferredTooltip
    draw()
    if (hidden) deferredTooltip = earlier
}
