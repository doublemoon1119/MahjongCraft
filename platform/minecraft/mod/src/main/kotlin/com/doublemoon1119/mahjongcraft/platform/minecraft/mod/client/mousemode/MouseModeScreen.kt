package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

/**
 * 滑鼠模式期間開著的透明畫面，讓游標可以自由移動。
 *
 * - 走路、蹲下、物品欄與切換視角等按鍵在畫面開著時不起作用。
 * - 聊天、指令與玩家列表的按鍵照常使用。聊天畫面關閉後由 [MouseModeController] 重新開啟這個畫面。
 * - 編輯畫面配置時點擊都不會傳到牌桌。
 * - 有動作可以選擇時在手牌右上方顯示按鈕。設定按鈕可以展開設定面板。其餘的點擊都交給牌桌。
 *
 * @property controller 滑鼠模式。
 * @property decisions 提供可以選擇的動作與倒數。
 * @property info 畫面邊緣的資訊。
 * @property positions 各個 HUD 的位置。
 * @param layoutExamples 編輯畫面配置時的範例內容。
 */
internal class MouseModeScreen(
    private val controller: MouseModeController,
    private val decisions: PlayerDecisionHudController,
    private val info: MouseModeInfoRenderer,
    private val positions: MouseModeHudPositions,
    layoutExamples: MouseModeLayoutExamples,
) : MahjongScreen(Component.translatable(MinecraftMouseModeKeys.TITLE)),
    TableOperationScreen {
    /** 操作按鈕與倒數。 */
    private val actions = MouseModeActionBar(decisions, positions::current)

    /** 設定按鈕與面板。 */
    private val settings = MouseModeSettingsPanel(
        controller = controller,
        editLayout = ::editLayout,
        openAllSettings = { controller.openAllSettings(this) },
    )

    /** 在牌桌上編輯畫面配置。結束時多點的一下不會點到牌。 */
    private val editor = MouseModeLayoutEditor(positions, layoutExamples, onFinished = controller::screenShown)

    override fun init() {
        controller.screenShown()
        updateActions()
        updateSettings()
    }

    override fun tick() {
        // 從客戶端設定返回時，滑鼠模式可能已經結束。
        if (!controller.isActive) {
            minecraft?.setScreen(null)
            return
        }
        updateActions()
    }

    /** 是否以 F1 隱藏介面，與原版共用同一個開關。隱藏時看不見的按鈕與資訊框也不能點。 */
    private val hidesInterface: Boolean get() = minecraft?.options?.hideGui == true

    /** 是否還按著 F1。按住時系統會重複送出按鍵，放開之前只切換一次。 */
    private var holdsHideKey = false

    /** 更新操作按鈕。旁觀時只能看，沒有按鈕。 */
    private fun updateActions() {
        if (controller.isSpectating) actions.clear() else actions.update(width, height, controller.handArea(width, height))
    }

    /** 更新設定按鈕與面板。面板往下展開時不蓋住手牌與它上方的按鈕。 */
    private fun updateSettings() {
        val bottom = controller.handArea(width, height)?.let { it.top - MouseModeHudLayout.GAP * 2 - MouseModeHudLayout.ACTION_HEIGHT }
        val (buttonWidth, buttonHeight) = MouseModeSettingsPanel.buttonSize()
        settings.update(
            width = width,
            height = height,
            maximumBottom = bottom ?: (height - MouseModeSettingsLayout.MARGIN),
            opener = MouseModeHudLayout(width, height, positions.current).place(MouseModeHudElement.SETTINGS_BUTTON, buttonWidth, buttonHeight),
        )
    }

    /** 結束畫面配置的編輯，例如對局結束時。沒有在編輯時沒有作用。 */
    fun finishEditing() = editor.finish()

    /** 收起設定面板，開始編輯畫面配置。 */
    private fun editLayout() {
        settings.close()
        editor.begin()
    }

    /**
     * 編輯畫面配置時的畫面。按鈕與倒數照常顯示但不能按，沒有內容的 HUD 以範例代替。
     *
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    private fun renderEditor(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        val hand = controller.handArea(width, height)
        val shown = info.shownAreas(width, height)
        val drawn = shown.keys.toMutableSet()
        if (!controller.isSpectating) {
            actions.render(context, NO_POINTER, NO_POINTER, delta, hand)
            if (actions.buttonsArea != null) drawn += MouseModeHudElement.ACTIONS
            if (actions.hasCountdown) drawn += MouseModeHudElement.COUNTDOWN
        }
        editor.update(width, height, hand, shown, buttons = actions.buttonsArea.takeUnless { controller.isSpectating })
        editor.render(context, mouseX, mouseY, delta, drawn, awaitsPlayer = !controller.isSpectating && decisions.decisionKey != null)
    }

    override fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        val tooltip = controller.takeTooltip()
        if (editor.isActive) {
            renderEditor(context, mouseX, mouseY, delta)
            return
        }
        updateSettings()
        if (!hidesInterface) {
            val pointsAtSettings = settings.contains(mouseX.toDouble(), mouseY.toDouble())
            if (!controller.isSpectating) {
                val pointer = if (pointsAtSettings) NO_POINTER to NO_POINTER else mouseX to mouseY
                actions.render(context, pointer.first, pointer.second, delta, controller.handArea(width, height))
            }
            context.pose().pushPose()
            context.pose().translate(0.0, 0.0, SETTINGS_Z)
            settings.render(context, mouseX, mouseY, delta)
            context.pose().popPose()
        }
        renderWidgets(context, mouseX, mouseY, delta)
        if (tooltip != null && pointsAtTable(mouseX.toDouble(), mouseY.toDouble())) {
            context.renderTooltip(font, Tooltip.splitTooltip(minecraft ?: return, tooltip), mouseX, mouseY)
        }
    }

    /**
     * 一個動作的按鈕中心。
     *
     * @param token 動作的權威 token。
     * @return 按鈕中心的 GUI 座標。沒有顯示這個動作時為 null。
     */
    fun buttonCenter(token: String): Pair<Int, Int>? = actions.buttonCenter(token)

    /**
     * 設定按鈕、設定面板或編輯畫面配置時的一顆按鈕的中心。
     *
     * @param label 按鈕上的文字。
     * @param occurrence 相同文字的按鈕中由上而下的第幾顆，從 0 開始。
     * @return 按鈕中心的 GUI 座標。沒有這顆按鈕時為 null。
     */
    fun settingsButtonCenter(label: String, occurrence: Int): Pair<Int, Int>? = if (editor.isActive) editor.buttonCenter(label) else settings.buttonCenter(label, occurrence)

    /**
     * 編輯畫面配置時一個 HUD 的範圍。
     *
     * @param element HUD。
     * @return 範圍。沒有在編輯時為 null。
     */
    fun editedArea(element: MouseModeHudElement): ScreenRectangle? = if (editor.isActive) editor.areaOf(element) else null

    /** 游標是否在看得到的設定按鈕或面板上。 */
    private fun pointsAtSettings(mouseX: Double, mouseY: Double): Boolean = !hidesInterface && settings.contains(mouseX, mouseY)

    override fun pointsAtTable(mouseX: Double, mouseY: Double): Boolean = !editor.isActive && (hidesInterface || !settings.contains(mouseX, mouseY) && !actions.contains(mouseX, mouseY) && !info.covers(mouseX, mouseY))

    override val showsHandAnalysis: Boolean get() = !editor.isActive && controller.settings.handAnalysisEnabled

    override fun analysisArea(width: Int, height: Int): ScreenRectangle = actions.analysisArea(this.width, this.height, width, height, controller.handArea(this.width, this.height))

    override fun automaticControlArea(width: Int, height: Int): ScreenRectangle = info.automaticControlArea(this.width, this.height, width, height)

    override val automaticControlOpacity: Float
        get() = info.visibility.toFloat()

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val client = minecraft ?: return false
        val options = client.options
        return when {
            controller.toggleKey.matches(keyCode, scanCode) -> {
                controller.toggle(client)
                true
            }

            // 編輯畫面配置時不開啟聊天或設定，也不隱藏介面。
            editor.isActive && (keyCode == GLFW.GLFW_KEY_F1 || blockedWhileEditing().any { it.matches(keyCode, scanCode) }) -> true

            controller.settingsKey.matches(keyCode, scanCode) -> {
                toggleSettings()
                true
            }

            options.keyChat.matches(keyCode, scanCode) || options.keyCommand.matches(keyCode, scanCode) -> {
                // 交給原版在這個 tick 開啟聊天畫面，聊天停用時的提示也由原版處理。
                client.setScreen(null)
                KeyMapping.click(InputConstants.getKey(keyCode, scanCode))
                true
            }

            // 原版只在沒有開啟畫面時處理這個按鍵。
            keyCode == GLFW.GLFW_KEY_F1 -> {
                if (!holdsHideKey) options.hideGui = !options.hideGui
                holdsHideKey = true
                true
            }

            keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT -> {
                controller.lookFromNextSeat(clockwise = keyCode == GLFW.GLFW_KEY_LEFT)
                true
            }

            options.keyPlayerList.matches(keyCode, scanCode) -> {
                options.keyPlayerList.isDown = true
                true
            }

            else -> super.keyPressed(keyCode, scanCode, modifiers)
        }
    }

    /** 編輯畫面配置時沒有作用的按鍵。 */
    private fun blockedWhileEditing(): List<KeyMapping> = listOfNotNull(controller.settingsKey, minecraft?.options?.keyChat, minecraft?.options?.keyCommand)

    override fun keyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_F1) holdsHideKey = false
        val playerList = minecraft?.options?.keyPlayerList
        if (playerList?.matches(keyCode, scanCode) == true) playerList.isDown = false
        return super.keyReleased(keyCode, scanCode, modifiers)
    }

    /** 展開或收起設定面板。隱藏介面時沒有作用。 */
    private fun toggleSettings() {
        if (!hidesInterface) settings.toggle()
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val client = minecraft
        if (client != null && controller.toggleKey.matchesMouse(button)) {
            controller.toggle(client)
            return true
        }
        if (editor.isActive) {
            editor.mouseClicked(mouseX, mouseY, button)
            return true
        }
        if (controller.settingsKey.matchesMouse(button)) {
            toggleSettings()
            return true
        }
        if (pointsAtSettings(mouseX, mouseY)) {
            controller.interruptBlankClicks()
            settings.mouseClicked(mouseX, mouseY, button)
            return true
        }
        if (client != null && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (pointsAtTable(mouseX, mouseY) && controller.acceptsClicks(client)) controller.clickSecondary()
            return true
        }
        if (client == null || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return super.mouseClicked(mouseX, mouseY, button)
        val seat = if (hidesInterface) null else info.seatAt(mouseX, mouseY)
        if (seat != null && controller.isSpectating) {
            controller.lookFrom(seat)
        } else if (controller.acceptsClicks(client)) {
            if (pointsAtTable(mouseX, mouseY)) {
                controller.clickTable(client)
            } else {
                controller.interruptBlankClicks()
                actions.mouseClicked(mouseX, mouseY, button)
            }
        }
        return true
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (pointsAtSettings(mouseX, mouseY)) settings.mouseScrolled(amount) else controller.zoomBy(amount)
        return true
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (editor.isActive) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) editor.mouseDragged(mouseX, mouseY)
            return true
        }
        return settings.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        settings.endDrag()
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) editor.endDrag()
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun endPointerDrags() {
        settings.endDrag()
        editor.cancelDrag()
    }

    /** 按 Esc 時先完成畫面配置的編輯，或收起看得到的設定面板，都沒有時離開滑鼠模式。 */
    override fun onClose() {
        if (editor.isActive) {
            editor.finish()
            return
        }
        if (settings.isOpen && !hidesInterface) {
            settings.close()
            return
        }
        controller.leave()
        super.onClose()
    }

    override fun removed() {
        endPointerDrags()
        minecraft?.options?.keyPlayerList?.isDown = false
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        /** 游標不在任何按鈕上時的座標。 */
        const val NO_POINTER: Int = -1

        /** 設定按鈕與面板畫在操作按鈕上面，移到同一個地方時仍然看得到。 */
        const val SETTINGS_Z: Double = 200.0
    }
}
