package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeLayoutExamples
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePanelScale
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 在牌桌上編輯畫面配置時的範例內容，與 HUD 位置編輯器使用相同的畫法。
 *
 * @property previews 畫出範例內容。
 * @property displays 自動操作顯示解析器。
 */
class MouseModeLayoutExampleRenderer(
    private val previews: MahjongHudPreviewRenderer,
    private val displays: AutomaticControlDisplayResolver,
) : MouseModeLayoutExamples {
    /** 操作按鈕的範例，只有碰與跳過。 */
    private val scenario: HudPreviewScenario = HudPreviewScenario.CALL.let { call ->
        val shown = setOf(BuiltInGameActionIds.PON, BuiltInGameActionIds.PASS)
        call.copy(prompt = call.prompt.copy(actions = call.prompt.actions.filter { it.actionId in shown }))
    }

    override fun size(element: MouseModeHudElement, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        val size = previews.size(
            element = HudElement.entries.first { it.mouseModeElement == element },
            scenario = scenario,
            automaticControlLabels = AutomaticControlPreviewLabels.of(displays),
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            panelScale = MouseModePanelScale.current(screenWidth, screenHeight),
        )
        return (size?.width ?: 0) to (size?.height ?: 0)
    }

    override fun render(context: GuiCanvas, element: MouseModeHudElement, area: ScreenRectangle) = previews.renderMouseModeAt(
        context = context,
        element = element,
        scenario = scenario,
        area = area,
        automaticControlLabels = AutomaticControlPreviewLabels.of(displays),
        opacity = 1f,
        panelScale = MouseModePanelScale.current(context.guiWidth(), context.guiHeight()),
    )
}
