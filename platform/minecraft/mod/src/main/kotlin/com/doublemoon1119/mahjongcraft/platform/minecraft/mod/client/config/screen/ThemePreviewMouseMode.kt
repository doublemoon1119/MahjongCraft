package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeActionBar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeDicePopupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHandArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudAreas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.DiceRollPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 主題預覽中的滑鼠模式：從滑鼠模式的角度看著示範牌桌，加上對局中會看到的資訊、按鈕與提示。
 *
 * 鏡頭與位置使用預設設定，不受玩家的個人設定影響，也不能操作。
 *
 * @property hud 以範例內容繪製滑鼠模式的資訊與按鈕。
 */
internal class ThemePreviewMouseMode(private val hud: MahjongHudPreviewRenderer) {
    /** 操作按鈕的範例：只有碰與跳過，按鈕旁邊還放得下不能按的按鈕。 */
    private val scenario = HudPreviewScenario.CALL.let { call ->
        call.copy(prompt = call.prompt.copy(triggerTileAssetKey = null, actions = call.prompt.actions.filter { it.actionId in ACTIONS }))
    }

    /** 示範牌桌。 */
    private val table = MouseModeDemoTable()

    /**
     * 在指定的範圍中央以一般遊戲畫面的比例畫出滑鼠模式，資訊與按鈕依相同比例縮小。
     *
     * @param context 畫面繪製環境。
     * @param scenes 場景的繪製器。
     * @param area 畫面上的範圍。
     */
    fun render(context: GuiGraphics, scenes: GuideSceneRenderer, area: ScreenRectangle) {
        if (area.width() <= 0 || area.height() <= 0) return
        val scale = minOf(area.width().toFloat() / SCREEN_WIDTH, area.height().toFloat() / SCREEN_HEIGHT)
        val shownWidth = (SCREEN_WIDTH * scale).roundToInt()
        val shownHeight = (SCREEN_HEIGHT * scale).roundToInt()
        val shown = ScreenRectangle(area.left() + (area.width() - shownWidth) / 2, area.top() + (area.height() - shownHeight) / 2, shownWidth, shownHeight)
        val view = table.view(MouseModeConfig(), aspect = SCREEN_WIDTH.toDouble() / SCREEN_HEIGHT)
        context.enableScissor(shown.left(), shown.top(), shown.right(), shown.bottom())
        scenes.render(context, view.scene, view.shot, shown)
        val matrices = context.pose()
        matrices.pushPose()
        matrices.translate(shown.left().toFloat(), shown.top().toFloat(), 0f)
        matrices.scale(scale, scale, 1f)
        renderInterface(context, view, SCREEN_WIDTH, SCREEN_HEIGHT)
        matrices.popPose()
        context.disableScissor()
    }

    /**
     * 畫出牌桌前面的資訊、按鈕與提示。
     *
     * @param context 畫面繪製環境，座標從範圍的左上角開始。
     * @param view 示範牌桌與鏡頭。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     */
    private fun renderInterface(context: GuiGraphics, view: MouseModeDemoTable.View, width: Int, height: Int) {
        val hand = MouseModeHandArea.of(view.hand, width, height)
        val layout = MouseModeHudLayout(width, height, MouseModeHudLayoutConfig())
        val actions = hud.mouseModeActions(scenario, layout, hand)
        val areas = MouseModeHudAreas.of(
            layout = layout,
            hand = hand,
            shown = emptyMap(),
            sizeOf = { element ->
                if (element in ELEMENTS) {
                    hud.size(
                        element = HudElement.entries.first { it.mouseModeElement == element },
                        scenario = scenario,
                        automaticControlLabels = emptyList(),
                        screenWidth = width,
                        screenHeight = height,
                    )?.let { it.width to it.height } ?: (0 to 0)
                } else {
                    0 to 0
                }
            },
            actions = actions,
        )
        renderPopups(context, view, width, height)
        ELEMENTS.forEach { element ->
            hud.renderMouseModeAt(
                context = context,
                element = element,
                scenario = scenario,
                area = areas.getValue(element),
                automaticControlLabels = emptyList(),
                opacity = 1f,
                actions = actions,
            )
        }
        val leftmost = (actions.buttons + listOfNotNull(actions.skip)).minByOrNull { it.left() } ?: return
        renderDisabledButton(context, right = leftmost.left() - MouseModeHudLayout.GAP, top = leftmost.top(), height = leftmost.height())
    }

    /**
     * 畫出打牌與擲骰結果的提示。
     *
     * @param context 畫面繪製環境。
     * @param view 示範牌桌與鏡頭。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     */
    private fun renderPopups(context: GuiGraphics, view: MouseModeDemoTable.View, width: Int, height: Int) {
        val aspect = width.toDouble() / height
        view.scene.discard()?.let { tile ->
            val (right, up) = view.shot.screenPosition(tile.x, tile.y, tile.z, aspect) ?: return@let
            hud.renderMouseModePopup(
                context = context,
                assetKey = tile.assetKey ?: return@let,
                centerX = ((1 + right) / 2 * width).roundToInt(),
                tileTop = ((1 - up) / 2 * height).roundToInt(),
            )
        }
        val diceWidth = DiceRollPanel.width(DICE_POINTS.size).roundToInt()
        val diceHeight = DiceRollPanel.PANEL_HEIGHT.roundToInt()
        MouseModeDicePopupRenderer.draw(
            context = context,
            area = ScreenRectangle((width * DICE_CENTER).roundToInt() - diceWidth / 2, (height * DICE_MIDDLE).roundToInt() - diceHeight / 2, diceWidth, diceHeight),
            points = DICE_POINTS,
            frame = DiceRollPanel.Frame(opacity = 1f, diceScale = 1f),
        )
    }

    /**
     * 畫出還沒選夠牌時不能按的按鈕。
     *
     * @param context 畫面繪製環境。
     * @param right 右界。
     * @param top 上界。
     * @param height 高度。
     */
    private fun renderDisabledButton(context: GuiGraphics, right: Int, top: Int, height: Int) {
        val label = Component.translatable(MinecraftMouseModeKeys.CONFIRM_SELECTION)
        val width = MouseModeActionBar.buttonWidth(Minecraft.getInstance().font, label)
        val button = RestartableMarqueeButtonWidget.builder(Component.empty()) {}.dimensions(right - width, top, width, height).build()
        button.drawsDarkPlate = true
        button.active = false
        MouseModeActionBar.renderButton(context, button, 1f, NO_POINTER, NO_POINTER, 0f) {
            MouseModeActionBar.drawLabel(context, label, right - width / 2, top, active = false)
        }
    }

    /** 範例的內容。 */
    companion object {
        /** 顯示的資訊與按鈕。手牌分析與自動操作狀態已經在前一頁。 */
        private val ELEMENTS: List<MouseModeHudElement> = MouseModeHudElement.entries - setOf(MouseModeHudElement.AUTOMATIC_CONTROL, MouseModeHudElement.HAND_ANALYSIS)

        /** 範例的操作。 */
        private val ACTIONS: Set<String> = setOf(BuiltInGameActionIds.PON, BuiltInGameActionIds.PASS)

        /** 範例畫面的寬度。 */
        private const val SCREEN_WIDTH: Int = 560

        /** 範例畫面的高度。 */
        private const val SCREEN_HEIGHT: Int = 315

        /** 擲骰結果的水平位置，以範圍的寬度為 1。 */
        private const val DICE_CENTER: Double = 0.5

        /** 擲骰結果的垂直位置，以範圍的高度為 1。 */
        private const val DICE_MIDDLE: Double = 0.24

        /** 範例的點數。 */
        private val DICE_POINTS: List<Int> = listOf(3, 5)

        /** 範例不跟隨游標。 */
        private const val NO_POINTER: Int = -1

        /** 範例的牌桌。 */
        val scene: GuideScene get() = MouseModeDemoTable().view(MouseModeConfig(), aspect = SCREEN_WIDTH.toDouble() / SCREEN_HEIGHT).scene

        /**
         * 提示要指著的牌：對手最後打出的那張。
         *
         * @return 牌。沒有時為 null。
         */
        private fun GuideScene.discard() = tiles.lastOrNull { it.region == GuideSceneRegion.RIVER && it.assetKey != null }
    }
}
