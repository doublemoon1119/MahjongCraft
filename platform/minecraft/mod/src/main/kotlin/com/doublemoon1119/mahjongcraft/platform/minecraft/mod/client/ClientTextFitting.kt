package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component

/**
 * 依客戶端字型實際寬度裁切文字。裁切後的文字不保留樣式。
 *
 * @param textRenderer 目前 client 使用的字型測量器。
 * @param text 原始文字。
 * @param maximumWidth 可用的像素寬度。
 * @return 原始文字或附加省略號的裁切文字。連省略號都放不下時為空文字。
 */
internal fun fitClientText(
    textRenderer: Font,
    text: Component,
    maximumWidth: Int,
): Component = if (textRenderer.width(text) <= maximumWidth) {
    text
} else {
    Component.literal(fitClientText(text.string, maximumWidth, textRenderer::width))
}

/**
 * 依可用寬度裁切文字，所有客戶端畫面共用這個省略規則：放得下時原樣回傳，放不下時保留最長的開頭並補上省略號。
 *
 * @param text 原始文字。
 * @param maximumWidth 可用的像素寬度。
 * @param width 寬度量測函式。
 * @return 原始文字或附加省略號的裁切文字，不會超出可用寬度。連省略號都放不下時為空文字。
 */
internal fun fitClientText(
    text: String,
    maximumWidth: Int,
    width: (String) -> Int,
): String {
    if (width(text) <= maximumWidth) return text
    if (width(ELLIPSIS) > maximumWidth) return ""
    var end = text.length
    while (end > 0 && width(text.substring(0, end) + ELLIPSIS) > maximumWidth) end = text.offsetByCodePoints(end, -1)
    return text.substring(0, end) + ELLIPSIS
}

/** 文字被裁切時補在尾端的省略號。 */
private const val ELLIPSIS: String = "…"
