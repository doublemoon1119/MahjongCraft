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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.DiceRollPanel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 滑鼠模式的示意畫面：從滑鼠模式的角度看著示範牌桌，加上對局中會看到的資訊、按鈕與提示。
 *
 * 鏡頭與位置使用預設設定，不受玩家的個人設定影響，也不能操作。
 *
 * @property hud 以範例內容繪製滑鼠模式的資訊與按鈕。
 * @property contents 要顯示哪些內容。
 */
internal class MouseModeDemoRenderer(private val hud: MahjongHudPreviewRenderer, private val contents: Contents) {
    /**
     * 示意畫面的內容。兩種都有各家資訊、本局資訊、操作按鈕、倒數、設定按鈕與打牌的提示，大小也相同。
     *
     * @property showsEveryPanel 是否再加上不會與碰同時出現的東西：擲骰的結果與不能按的按鈕。
     */
    enum class Contents(val showsEveryPanel: Boolean) {
        /** 主題預覽：展示各種面板與按鈕的外觀。 */
        THEME(showsEveryPanel = true),

        /** 「如何開始」：與對局中看到的畫面相同。 */
        GUIDE(showsEveryPanel = false),
    }

    /** 示意畫面中可以指著看說明的部分。 */
    enum class Part {
        /** 自己的手牌。 */
        HAND,

        /** 操作按鈕。 */
        ACTIONS,

        /** 倒數。 */
        COUNTDOWN,

        /** 設定按鈕。 */
        SETTINGS,

        /** 左上角的本局資訊。 */
        ROUND_INFO,

        /** 一家的資訊。 */
        PLAYER,

        /** 剛打出的牌的提示。 */
        DISCARD,

        /** 桌面中央的局況面板。 */
        TABLE_STATUS,
    }

    /**
     * 游標指著的部分。
     *
     * @property part 哪個部分。
     * @property area 它在畫面上的範圍。
     */
    data class Hover(val part: Part, val area: ScreenRectangle)

    /** 操作按鈕的範例：碰左邊玩家剛打出的牌，或是跳過。按鈕旁邊還放得下不能按的按鈕。 */
    private val scenario = HudPreviewScenario.CALL.let { call ->
        val actions = listOf(
            previewAction(BuiltInGameActionIds.PON, List(MELD_SIZE) { MouseModeDemoRound.PUNG.calledTile }),
            previewAction(BuiltInGameActionIds.PASS, emptyList()),
        )
        call.copy(prompt = call.prompt.copy(triggerTileAssetKey = null, actions = actions))
    }

    /** 示範牌桌。 */
    private val table = MouseModeDemoTable(MouseModeDemoRound.PUNG)

    /**
     * 在指定的範圍中央以一般遊戲畫面的比例畫出滑鼠模式，資訊與按鈕依相同比例縮小。
     *
     * @param context 畫面繪製環境。
     * @param scenes 場景的繪製器。
     * @param area 畫面上的範圍。
     * @param mouseX 游標水平位置。預設不指著任何東西。
     * @param mouseY 游標垂直位置。
     * @return 游標指著的部分。沒有指著 [Part] 之一時為 null。
     */
    fun render(context: GuiGraphics, scenes: GuideSceneRenderer, area: ScreenRectangle, mouseX: Int = OUTSIDE, mouseY: Int = OUTSIDE): Hover? {
        if (area.width() <= 0 || area.height() <= 0) return null
        val screenWidth = SCREEN_WIDTH
        val screenHeight = (SCREEN_WIDTH / ASPECT).roundToInt()
        val scale = minOf(area.width().toFloat() / screenWidth, area.height().toFloat() / screenHeight)
        val shownWidth = (screenWidth * scale).roundToInt()
        val shownHeight = (screenHeight * scale).roundToInt()
        val shown = ScreenRectangle(area.left() + (area.width() - shownWidth) / 2, area.top() + (area.height() - shownHeight) / 2, shownWidth, shownHeight)
        val view = table.view(MouseModeConfig(), aspect = screenWidth.toDouble() / screenHeight)
        context.enableScissor(shown.left(), shown.top(), shown.right(), shown.bottom())
        scenes.render(context, view.scene, view.shot, shown)
        val matrices = context.pose()
        matrices.pushPose()
        matrices.translate(shown.left().toFloat(), shown.top().toFloat(), 0f)
        matrices.scale(scale, scale, 1f)
        val parts = renderInterface(context, view, screenWidth, screenHeight)
        matrices.popPose()
        context.disableScissor()
        return parts.map { (part, place) ->
            val left = shown.left() + (place.left() * scale).roundToInt()
            val top = shown.top() + (place.top() * scale).roundToInt()
            Hover(part = part, area = ScreenRectangle(left, top, (place.width() * scale).roundToInt(), (place.height() * scale).roundToInt()))
        }.firstOrNull { it.area.contains(mouseX, mouseY) }
    }

    /** 範圍是否包含一個位置。 */
    private fun ScreenRectangle.contains(x: Int, y: Int): Boolean = x in left() until right() && y in top() until bottom()

    /**
     * 畫出牌桌前面的資訊、按鈕與提示。
     *
     * @param context 畫面繪製環境，座標從範圍的左上角開始。
     * @param view 示範牌桌與鏡頭。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     * @return 各部分的範圍，蓋在上面的排在前面。
     */
    private fun renderInterface(context: GuiGraphics, view: MouseModeDemoTable.View, width: Int, height: Int): List<Pair<Part, ScreenRectangle>> {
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
        val discard = renderDiscard(context, view, width, height)
        if (contents.showsEveryPanel) renderDice(context, width, height)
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
        val buttons = actions.buttons + listOfNotNull(actions.skip)
        if (contents.showsEveryPanel) {
            buttons.minByOrNull { it.left() }?.let { leftmost ->
                renderDisabledButton(context, right = leftmost.left() - MouseModeHudLayout.GAP, top = leftmost.top(), height = leftmost.height())
            }
        }
        val handLeft = ((1 + 2 * view.hand.right - view.hand.standingRight) / 2 * width).roundToInt()
        val handBottom = ((1 - view.hand.bottom) / 2 * height).roundToInt()
        return listOf(Part.SETTINGS to areas.getValue(MouseModeHudElement.SETTINGS_BUTTON)) +
            buttons.map { Part.ACTIONS to it } +
            (Part.COUNTDOWN to areas.getValue(MouseModeHudElement.COUNTDOWN)) +
            (Part.ROUND_INFO to areas.getValue(MouseModeHudElement.ROUND_INFO)) +
            PLAYERS.map { Part.PLAYER to areas.getValue(it) } +
            listOfNotNull(discard?.let { Part.DISCARD to it }) +
            (Part.HAND to ScreenRectangle(handLeft, hand.top, hand.right - handLeft, handBottom - hand.top)) +
            listOfNotNull(tableStatusArea(view, width, height)?.let { Part.TABLE_STATUS to it })
    }

    /**
     * 桌面中央的局況面板在畫面上的範圍。
     *
     * @param view 示範牌桌與鏡頭。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     * @return 包住面板四個角的範圍。看不到面板時為 null。
     */
    private fun tableStatusArea(view: MouseModeDemoTable.View, width: Int, height: Int): ScreenRectangle? {
        val panel = view.scene.tableStatus ?: return null
        val half = TableStatusPanelRenderer.HALF.toDouble()
        val corners = listOf(-half to -half, -half to half, half to -half, half to half).map { (x, z) ->
            view.shot.screenPosition(panel.x + x, panel.y, panel.z + z, width.toDouble() / height) ?: return null
        }
        val left = ((1 + corners.minOf { it.first }) / 2 * width).roundToInt()
        val right = ((1 + corners.maxOf { it.first }) / 2 * width).roundToInt()
        val top = ((1 - corners.maxOf { it.second }) / 2 * height).roundToInt()
        val bottom = ((1 - corners.minOf { it.second }) / 2 * height).roundToInt()
        return ScreenRectangle(left, top, right - left, bottom - top)
    }

    /**
     * 畫出剛打出的牌的提示。
     *
     * @param context 畫面繪製環境。
     * @param view 示範牌桌與鏡頭。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     * @return 提示的範圍。看不到那張牌時為 null。
     */
    private fun renderDiscard(context: GuiGraphics, view: MouseModeDemoTable.View, width: Int, height: Int): ScreenRectangle? {
        val tile = view.scene.tiles.lastOrNull { it.region == GuideSceneRegion.RIVER } ?: return null
        val (right, up) = view.shot.screenPosition(tile.x, tile.y, tile.z, width.toDouble() / height) ?: return null
        return hud.renderMouseModePopup(
            context = context,
            assetKey = tile.assetKey ?: return null,
            centerX = ((1 + right) / 2 * width).roundToInt(),
            tileTop = ((1 - up) / 2 * height).roundToInt(),
        )
    }

    /**
     * 畫出擲骰的結果。
     *
     * @param context 畫面繪製環境。
     * @param width 範圍的寬度。
     * @param height 範圍的高度。
     */
    private fun renderDice(context: GuiGraphics, width: Int, height: Int) {
        val diceWidth = DiceRollPanel.width(MouseModeDemoRound.DICE_POINTS.size).roundToInt()
        val diceHeight = DiceRollPanel.PANEL_HEIGHT.roundToInt()
        MouseModeDicePopupRenderer.draw(
            context = context,
            area = ScreenRectangle((width * DICE_CENTER).roundToInt() - diceWidth / 2, (height * DICE_MIDDLE).roundToInt() - diceHeight / 2, diceWidth, diceHeight),
            points = MouseModeDemoRound.DICE_POINTS,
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
        /** 示範的遊戲畫面有多寬。越窄，資訊與按鈕顯示得越大。 */
        private const val SCREEN_WIDTH: Int = 560

        /** 顯示的資訊與按鈕。沒有手牌分析與自動操作狀態。 */
        private val ELEMENTS: List<MouseModeHudElement> = MouseModeHudElement.entries - setOf(MouseModeHudElement.AUTOMATIC_CONTROL, MouseModeHudElement.HAND_ANALYSIS)

        /** 各家的資訊。 */
        private val PLAYERS: List<MouseModeHudElement> = listOf(
            MouseModeHudElement.PLAYER_SELF,
            MouseModeHudElement.PLAYER_RIGHT,
            MouseModeHudElement.PLAYER_ACROSS,
            MouseModeHudElement.PLAYER_LEFT,
        )

        /** 碰出的張數。 */
        private const val MELD_SIZE: Int = 3

        /** 示意畫面的寬度除以高度。 */
        const val ASPECT: Double = 16.0 / 9

        /** 游標沒有指著示意畫面時的位置。 */
        private const val OUTSIDE: Int = Int.MIN_VALUE / 2

        /** 擲骰結果的水平位置，以範圍的寬度為 1。 */
        private const val DICE_CENTER: Double = 0.5

        /** 擲骰結果的垂直位置，以範圍的高度為 1。 */
        private const val DICE_MIDDLE: Double = 0.24

        /** 範例不跟隨游標。 */
        private const val NO_POINTER: Int = -1

        /** 範例的牌桌。 */
        val scene: GuideScene get() = MouseModeDemoTable(MouseModeDemoRound.PUNG).view(MouseModeConfig(), aspect = ASPECT).scene
    }
}
