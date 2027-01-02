package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handbook

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.drawButtonImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongButton
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.network.chat.Component

/**
 * 麻將手冊快捷畫面的入口按鈕：一般按鈕底，左側物品圖示，右側名稱與一行灰色說明。放不下的文字截斷，
 * 說明被截斷時以提示框顯示全文。有使用條件的入口改以黃色顯示條件，提示框列出條件與說明。
 *
 * @param x 按鈕左界。
 * @param y 按鈕上界。
 * @param width 按鈕寬度。
 * @param height 按鈕高度。
 * @property entry 這個按鈕代表的入口。
 * @param onPress 按下時執行的動作。
 */
internal class HandbookEntryButton(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    private val entry: HandbookEntry,
    onPress: OnPress,
) : MahjongButton(
    x = x,
    y = y,
    width = width,
    height = height,
    message = Component.translatable(entry.titleKey),
    onPress = onPress,
    narration = DEFAULT_NARRATION,
) {
    /** 入口名稱。 */
    private val title: Component = Component.translatable(entry.titleKey)

    /** 入口說明。 */
    private val description: Component = Component.translatable(entry.descriptionKey)

    /** 使用條件。沒有時為 null。 */
    private val requirement: Component? = entry.requirementKey?.let(Component::translatable)

    /** 名稱下方的文字。 */
    private val subtitle: Component = requirement ?: description

    /** 上次設定提示框時說明是否被截斷，避免每幀重建提示框。 */
    private var descriptionTruncated: Boolean? = null

    override fun renderContents(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        if (!context.drawButtonImage(button = this, alpha = alpha)) {
            val originalMessage = message
            try {
                setMessage(Component.empty())
                super.renderContents(context, mouseX, mouseY, delta)
            } finally {
                setMessage(originalMessage)
            }
        }
        val textRenderer = Minecraft.getInstance().font
        context.renderItem(entry.icon, x + ICON_INSET, y + (height - ICON_SIZE) / 2)
        val textLeft = x + ICON_INSET + ICON_SIZE + ICON_TEXT_GAP
        val textWidth = (x + width - TEXT_RIGHT_INSET - textLeft).coerceAtLeast(1)
        val color = if (active) TITLE_COLOR else DISABLED_COLOR
        context.drawString(textRenderer, fitClientText(textRenderer, title, textWidth), textLeft, y + TITLE_TOP, color)
        context.drawString(textRenderer, fitClientText(textRenderer, subtitle, textWidth), textLeft, y + DESCRIPTION_TOP, if (requirement == null) DESCRIPTION_COLOR else REQUIREMENT_COLOR)
        val truncated = textRenderer.width(subtitle) > textWidth
        if (truncated != descriptionTruncated) {
            descriptionTruncated = truncated
            val grayDescription = description.copy().withStyle(ChatFormatting.GRAY)
            setTooltip(
                tooltip = when {
                    requirement != null -> Tooltip.create(requirement.copy().withStyle(ChatFormatting.YELLOW).append("\n").append(grayDescription))
                    truncated -> Tooltip.create(grayDescription)
                    else -> null
                },
            )
        }
    }

    /** 尺寸與顏色。 */
    private companion object {
        /** 物品圖示的邊長。 */
        const val ICON_SIZE = 16

        /** 圖示與按鈕左緣的距離。 */
        const val ICON_INSET = 8

        /** 圖示與文字之間的距離。 */
        const val ICON_TEXT_GAP = 8

        /** 文字與按鈕右緣的距離。 */
        const val TEXT_RIGHT_INSET = 6

        /** 名稱距按鈕上緣的距離。 */
        const val TITLE_TOP = 6

        /** 說明距按鈕上緣的距離。 */
        const val DESCRIPTION_TOP = 18

        /** 名稱顏色。 */
        const val TITLE_COLOR = 0xFFFFFF

        /** 停用時的名稱顏色。 */
        const val DISABLED_COLOR = 0xA0A0A0

        /** 說明顏色。 */
        const val DESCRIPTION_COLOR = 0xC8C8C8

        /** 使用條件的顏色。 */
        const val REQUIREMENT_COLOR = 0xFFFF55
    }
}
