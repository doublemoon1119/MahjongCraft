package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget

/** 以一般狀態的底圖代替停用狀態時的亮度。 */
private const val SUBSTITUTED_DISABLED_BRIGHTNESS = 0.5f

/** 深色底的 ARGB 顏色，也用於滑鼠模式的倒數底框。 */
internal const val DARK_PLATE_COLOR: Int = 0xD0101722.toInt()

/** 游標停留時深色按鈕的底色。 */
private const val DARK_BUTTON_HOVER_COLOR: Int = 0xD0304258.toInt()

/** 深色按鈕的外框顏色。 */
private const val DARK_BUTTON_OUTLINE_COLOR: Int = 0xFF8A98A8.toInt()

/** 游標停留時深色按鈕的外框顏色。 */
private const val DARK_BUTTON_HOVER_OUTLINE_COLOR: Int = 0xFFFFFFFF.toInt()

/** 停用的深色按鈕的外框顏色。 */
private const val DARK_BUTTON_DISABLED_OUTLINE_COLOR: Int = 0xFF46505C.toInt()

/**
 * 資源包有提供按鈕底圖時，依按鈕的狀態畫出底圖，不畫文字。
 *
 * 停用時沒有自己的底圖，以一般狀態的底圖調暗代替。
 *
 * @param button 要繪製的按鈕。
 * @param alpha 按鈕的不透明度，0 到 1。
 * @param selector 是否為展開下拉選單的按鈕。
 * @return 有底圖時為 true。為 false 時沒有畫任何東西，呼叫端畫原版按鈕。
 */
internal fun GuiGraphics.drawButtonImage(button: AbstractWidget, alpha: Float, selector: Boolean = false): Boolean {
    val background = when {
        !button.active -> if (selector) InterfaceBackground.SELECTOR_DISABLED else InterfaceBackground.BUTTON_DISABLED
        button.isHoveredOrFocused -> if (selector) InterfaceBackground.SELECTOR_HOVER else InterfaceBackground.BUTTON_HOVER
        else -> if (selector) InterfaceBackground.SELECTOR else InterfaceBackground.BUTTON
    }
    val selected = InterfaceBackgroundImages.select(background) ?: return false
    val brightness = if (selected.substituted && !button.active) SUBSTITUTED_DISABLED_BRIGHTNESS else 1f
    setColor(brightness, brightness, brightness, alpha)
    drawBackgroundImage(
        background = background,
        left = button.x,
        top = button.y,
        right = button.x + button.width,
        bottom = button.y + button.height,
        highlightsSubstitute = button.active,
    )
    setColor(1f, 1f, 1f, 1f)
    return true
}

/**
 * 依按鈕的狀態畫出深色半透明底與細框，不畫文字。
 *
 * @param button 要繪製的按鈕。
 * @param alpha 按鈕的不透明度，0 到 1。
 */
internal fun GuiGraphics.drawDarkButton(button: AbstractWidget, alpha: Float) {
    val hovered = button.active && button.isHoveredOrFocused
    val outline = when {
        !button.active -> DARK_BUTTON_DISABLED_OUTLINE_COLOR
        hovered -> DARK_BUTTON_HOVER_OUTLINE_COLOR
        else -> DARK_BUTTON_OUTLINE_COLOR
    }
    flush()
    RenderSystem.enableBlend()
    setColor(1f, 1f, 1f, alpha)
    fill(button.x, button.y, button.x + button.width, button.y + button.height, if (hovered) DARK_BUTTON_HOVER_COLOR else DARK_PLATE_COLOR)
    renderOutline(button.x, button.y, button.width, button.height, outline)
    flush()
    setColor(1f, 1f, 1f, 1f)
}
