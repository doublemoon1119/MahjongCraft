package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorX
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.guiCursorY
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.measuringTimeNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.isControlHeld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.keyboardKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.matchesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.matchesMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 滑鼠模式期間開著的透明畫面，讓游標可以自由移動。
 *
 * - 走路、蹲下、物品欄與切換視角等按鍵在畫面開著時不起作用。
 * - 聊天、指令與玩家列表的按鍵照常使用。聊天畫面關閉後由 [MouseModeController] 重新開啟這個畫面。
 * - 編輯畫面配置時點擊都不會傳到牌桌。
 * - 有動作可以選擇時在手牌右上方顯示按鈕。設定按鈕可以展開設定面板。其餘的點擊都交給牌桌。
 * - 在牌桌的空白處按住左鍵時，各家的資訊改為顯示與自己的分差。
 * - 指著吃、碰、槓的按鈕時，會用到的手牌稍微浮起。
 * - 牌與操作按鈕在放開滑鼠時才作用，按住後移到別處放開就是取消。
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
        releaseWithoutFocus()
        // 從客戶端設定返回時，滑鼠模式可能已經結束。
        if (!controller.isActive) {
            gameClient?.setScreen(null)
            return
        }
        updateActions()
    }

    /** 是否以 F1 隱藏介面，與原版共用同一個開關。隱藏時看不見的按鈕與資訊框也不能點。 */
    private val hidesInterface: Boolean get() = gameClient?.options?.hideGui == true

    /** 還按著、放開之前只作用一次的按鍵。按住時系統會重複送出按鍵。 */
    private val heldKeys = mutableSetOf<Int>()

    /** 按下後還沒放開的滑鼠按鍵與指著的東西。放開時仍指著同一個東西才作用。 */
    private sealed interface HeldPress {
        /** 按住的滑鼠按鍵。 */
        val button: Int

        /**
         * 按在牌桌上。
         *
         * @property target 指著的東西。
         * @property mouseX 按下時滑鼠的水平位置。
         * @property mouseY 按下時滑鼠的垂直位置。
         * @property pressedAt 按下的時間。
         * @property clickable 放開時是否算點擊。為 false 時只能拖曳，或在空白處按住看分差。
         */
        data class OnTable(
            override val button: Int,
            val target: MouseModePress,
            val mouseX: Double,
            val mouseY: Double,
            val pressedAt: Duration,
            val clickable: Boolean = true,
        ) : HeldPress

        /** 正在拖曳自己的手牌。 */
        data class Arranging(override val button: Int) : HeldPress

        /**
         * 旁觀時正在轉動鏡頭。
         *
         * @property mouseX 上一次滑鼠的水平位置。
         * @property mouseY 上一次滑鼠的垂直位置。
         */
        data class Orbiting(override val button: Int, val mouseX: Double, val mouseY: Double) : HeldPress

        /**
         * 按在操作按鈕上。
         *
         * @property widget 操作按鈕。換了決策後按鈕會重新建立，不會是同一個。
         */
        data class OnAction(override val button: Int, val widget: Button) : HeldPress
    }

    /** 目前按住的東西。沒有時為 null。 */
    private var held: HeldPress? = null

    /** 是否在空白處按住左鍵，要把各家的分數改成與自己的分差。按得夠久才算，點擊時數字不會閃動。 */
    val comparesScores: Boolean get() = (held as? HeldPress.OnTable)?.let(::comparesScores) == true

    /** 按住的是不是空白處，而且已經按得夠久。 */
    private fun comparesScores(press: HeldPress.OnTable): Boolean = press.button == InputConstants.MOUSE_BUTTON_LEFT && press.target.isBlank && measuringTimeNow() - press.pressedAt >= COMPARING_DELAY

    /** 視窗失去焦點時不再處理按住的東西，回來後放開也不會打出牌。 */
    private fun releaseWithoutFocus() {
        if (gameClient?.isWindowActive != false) return
        endPointerDrags()
        heldKeys.clear()
    }

    /** 不再處理按住的東西。拖曳中的手牌恢復原本的順序。 */
    private fun dropHeld() {
        controller.cancelArranging()
        held = null
    }

    /** 提示的下界：手牌上方那一列按鈕的上面。沒有移動手牌時也在同樣的高度。 */
    private fun noticeBottom(): Int {
        val handTop = controller.handArea(width, height)?.top ?: (height * DEFAULT_HAND_TOP).toInt()
        return handTop - MouseModeHudLayout.ACTION_HEIGHT - MouseModeHudLayout.GAP * 2
    }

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
    private fun renderEditor(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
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

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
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
            context.layer(SETTINGS_Z) {
                settings.render(context, mouseX, mouseY, delta)
            }
        }
        renderWidgets(context, mouseX, mouseY, delta)
        if (!hidesInterface) controller.notice.render(context, bottom = noticeBottom())
        if (tooltip != null && pointsAtTable(mouseX.toDouble(), mouseY.toDouble())) {
            context.renderTooltip(font, Tooltip.splitTooltip(gameClient ?: return, tooltip), mouseX, mouseY)
        }
    }

    /**
     * 一個動作的按鈕中心。
     *
     * @param token 動作的權威 token。
     * @return 按鈕中心的 GUI 座標。沒有顯示這個動作時為 null。
     */
    fun buttonCenter(token: String): Pair<Int, Int>? = actions.buttonCenter(token)

    /** 確認選牌的按鈕中心。沒有在選好幾張牌時為 null。 */
    val confirmButtonCenter: Pair<Int, Int>? get() = actions.confirmButtonCenter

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

    /** 游標指著哪一個動作的按鈕。沒有時為 null。 */
    val pointedAction: PlayerDecisionActionDto?
        get() {
            val client = gameClient ?: return null
            // 切到別的視窗後游標已經不在按鈕上。
            if (!client.isWindowActive || editor.isActive || hidesInterface || controller.isSpectating || pointsAtSettings(client.guiCursorX, client.guiCursorY)) return null
            return actions.actionAt(client.guiCursorX, client.guiCursorY)
        }

    override val showsHandAnalysis: Boolean get() = !editor.isActive && controller.settings.handAnalysisEnabled

    override fun analysisArea(width: Int, height: Int): ScreenRectangle = actions.analysisArea(this.width, this.height, width, height, controller.handArea(this.width, this.height))

    override fun automaticControlArea(width: Int, height: Int): ScreenRectangle = info.automaticControlArea(this.width, this.height, width, height)

    override val automaticControlScale: Float get() = MouseModePanelScale.current(width, height).factor

    override val automaticControlOpacity: Float
        get() = info.visibility.toFloat()

    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val client = gameClient ?: return false
        val options = client.options
        return when {
            controller.toggleKey.matchesKey(keyCode, scanCode) -> {
                controller.toggle(client)
                true
            }

            // 編輯畫面配置時不開啟聊天或設定，也不隱藏介面。
            editor.isActive && (keyCode == InputConstants.KEY_F1 || blockedWhileEditing().any { it.matchesKey(keyCode, scanCode) }) -> true

            controller.settingsKey.matchesKey(keyCode, scanCode) -> {
                toggleSettings()
                true
            }

            options.keyChat.matchesKey(keyCode, scanCode) || options.keyCommand.matchesKey(keyCode, scanCode) -> {
                // 交給原版在這個 tick 開啟聊天畫面，聊天停用時的提示也由原版處理。
                client.setScreen(null)
                KeyMapping.click(keyboardKey(keyCode, scanCode))
                true
            }

            // 原版只在沒有開啟畫面時處理這個按鍵。
            keyCode == InputConstants.KEY_F1 -> {
                if (heldKeys.add(keyCode)) options.hideGui = !options.hideGui
                true
            }

            keyCode == InputConstants.KEY_LEFT || keyCode == InputConstants.KEY_RIGHT -> {
                if (heldKeys.add(keyCode)) controller.lookFromNextSeat(clockwise = keyCode == InputConstants.KEY_LEFT)
                true
            }

            options.keyPlayerList.matchesKey(keyCode, scanCode) -> {
                options.keyPlayerList.isDown = true
                true
            }

            else -> super.keyboardKeyPressed(keyCode, scanCode, modifiers)
        }
    }

    /** 編輯畫面配置時沒有作用的按鍵。 */
    private fun blockedWhileEditing(): List<KeyMapping> = listOfNotNull(controller.settingsKey, gameClient?.options?.keyChat, gameClient?.options?.keyCommand)

    override fun keyboardKeyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        heldKeys -= keyCode
        val playerList = gameClient?.options?.keyPlayerList
        if (playerList?.matchesKey(keyCode, scanCode) == true) playerList.isDown = false
        return super.keyboardKeyReleased(keyCode, scanCode, modifiers)
    }

    /** 展開或收起設定面板。隱藏介面時沒有作用。 */
    private fun toggleSettings() {
        if (hidesInterface) return
        dropHeld()
        settings.toggle()
    }

    /**
     * 按下滑鼠。設定、桌面中央的面板與旁觀時換方向馬上作用，牌、操作按鈕與結算面板等放開時才作用，見 [mouseButtonReleased]。
     */
    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val client = gameClient
        // 拖曳中按到別的按鍵時沒有作用，拖曳繼續。
        if (held?.let { it.button != button && (it is HeldPress.Arranging || it is HeldPress.Orbiting) } == true) return true
        dropHeld()
        if (client != null && controller.toggleKey.matchesMouseButton(button)) {
            controller.toggle(client)
            return true
        }
        if (editor.isActive) {
            editor.mouseClicked(mouseX, mouseY, button)
            return true
        }
        if (controller.settingsKey.matchesMouseButton(button)) {
            toggleSettings()
            return true
        }
        if (pointsAtSettings(mouseX, mouseY)) {
            controller.interruptBlankClicks()
            settings.mouseClicked(mouseX, mouseY, button)
            return true
        }
        if (client == null || button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) return super.mouseButtonPressed(mouseX, mouseY, button)
        val action = if (hidesInterface || button != InputConstants.MOUSE_BUTTON_LEFT) null else actions.buttonAt(mouseX, mouseY)
        if (settings.isOpen && !hidesInterface) {
            settings.close()
            // 點牌桌只收起設定，不會同時打出牌。操作按鈕有時間限制，照常作用。
            if (action == null) return true
        }
        press(client, mouseX, mouseY, button, action)
        return true
    }

    /**
     * 記下按住的東西。旁觀時點各家的資訊馬上換方向。
     *
     * @param client 用戶端。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鍵，左鍵或右鍵。
     * @param action 按到的操作按鈕。沒有時為 null。
     */
    private fun press(client: Minecraft, mouseX: Double, mouseY: Double, button: Int, action: Button?) {
        val left = button == InputConstants.MOUSE_BUTTON_LEFT
        val seat = if (hidesInterface || !left) null else info.seatAt(mouseX, mouseY)
        if (seat != null && controller.isSpectating) {
            controller.lookFrom(seat)
            return
        }
        if (!left && controller.canOrbit) {
            if (pointsAtTable(mouseX, mouseY)) held = HeldPress.Orbiting(button = button, mouseX = mouseX, mouseY = mouseY)
            return
        }
        if (!controller.acceptsClicks(client)) {
            val target = if (left && pointsAtTable(mouseX, mouseY)) controller.pressBeforeClicks(client) else null
            held = target?.let { HeldPress.OnTable(button = button, target = it, mouseX = mouseX, mouseY = mouseY, pressedAt = measuringTimeNow(), clickable = false) }
            return
        }
        if (pointsAtTable(mouseX, mouseY)) {
            val target = if (left) controller.pressTable(client) else controller.pressSecondary(client)
            held = target?.let { HeldPress.OnTable(button = button, target = it, mouseX = mouseX, mouseY = mouseY, pressedAt = measuringTimeNow()) }
        } else if (left) {
            controller.interruptBlankClicks()
            held = action?.let { HeldPress.OnAction(button = button, widget = it) }
        }
    }

    /**
     * 放開滑鼠時對按住的東西作用。
     *
     * @param client 用戶端。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param press 按住的東西。
     */
    private fun release(client: Minecraft, mouseX: Double, mouseY: Double, press: HeldPress) {
        // 按住期間換了決策，或視窗失去焦點時，放開不算點擊。
        val accepted = press is HeldPress.Arranging || press is HeldPress.Orbiting || controller.acceptsClicks(client)
        if (!accepted) return
        when (press) {
            is HeldPress.OnAction -> if (actions.buttonAt(mouseX, mouseY) === press.widget) press.widget.pressMouseButton(mouseX, mouseY, press.button)

            // 切換到別的視窗時系統會送出放開，這時取消拖曳。
            is HeldPress.Arranging -> if (client.isWindowActive) controller.finishArranging() else controller.cancelArranging()

            is HeldPress.Orbiting -> Unit

            is HeldPress.OnTable -> {
                // 看完分差放開時不算點了空白處。
                if (comparesScores(press)) {
                    controller.interruptBlankClicks()
                    return
                }
                // 結算面板上點不同的地方有不同的作用，拖動之後不算點擊。
                val dragged = abs(mouseX - press.mouseX) > SETTLEMENT_CLICK_TOLERANCE || abs(mouseY - press.mouseY) > SETTLEMENT_CLICK_TOLERANCE
                if (!press.clickable || !pointsAtTable(mouseX, mouseY) || press.target.settlement && dragged) return
                if (press.button == InputConstants.MOUSE_BUTTON_LEFT) controller.releaseTable(client, press.target) else controller.releaseSecondary(client, press.target)
            }
        }
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        when {
            pointsAtSettings(mouseX, mouseY) -> settings.mouseScrolled(amount)
            isControlHeld() -> controller.tiltBy(amount)
            else -> controller.zoomBy(amount)
        }
        return true
    }

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (editor.isActive) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) editor.mouseDragged(mouseX, mouseY)
            return true
        }
        return settings.mouseDragged(mouseY, button) || super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    /**
     * 拖曳按住的東西：自己的手牌改變順序，旁觀時右鍵轉動鏡頭。
     *
     * 原版的拖曳事件在按下並放開另一個按鍵後就不再送出，所以直接跟著滑鼠移動。
     */
    override fun mouseMoved(mouseX: Double, mouseY: Double) {
        super.mouseMoved(mouseX, mouseY)
        val client = gameClient ?: return
        val press = held ?: return
        if (press is HeldPress.Orbiting) {
            controller.orbitBy(right = mouseX - press.mouseX, down = mouseY - press.mouseY)
            held = press.copy(mouseX = mouseX, mouseY = mouseY)
            return
        }
        // 點擊時手稍微晃動不算拖曳。
        val startsArranging = press is HeldPress.OnTable && press.button == InputConstants.MOUSE_BUTTON_LEFT && abs(mouseX - press.mouseX) > ARRANGING_TOLERANCE
        if (press is HeldPress.OnTable && startsArranging && controller.canArrange(client, press.target)) {
            // 手牌正在讓位時還不能拿起，繼續拖曳時再試一次。已經拖動過，放開時不會打出。
            held = if (controller.startArranging(client, press.target, press.mouseX)) HeldPress.Arranging(press.button) else press.copy(clickable = false)
        }
        if (held is HeldPress.Arranging) controller.arrangeTo(client, mouseX)
    }

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            settings.endDrag()
            editor.endDrag()
        }
        val client = gameClient
        held?.takeIf { it.button == button }?.let { press ->
            held = null
            if (client != null) release(client, mouseX, mouseY, press)
        }
        return super.mouseButtonReleased(mouseX, mouseY, button)
    }

    override fun endPointerDrags() {
        dropHeld()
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
        controller.keepZoom()
        endPointerDrags()
        gameClient?.options?.keyPlayerList?.isDown = false
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        /** 游標不在任何按鈕上時的座標。 */
        const val NO_POINTER: Int = -1

        /** 設定按鈕與面板畫在操作按鈕上面，移到同一個地方時仍然看得到。 */
        const val SETTINGS_Z: Float = 200f

        /** 點結算面板時，按下與放開之間最多可以移動多遠。 */
        const val SETTLEMENT_CLICK_TOLERANCE: Double = 6.0

        /** 沒有移動手牌時，以畫面高度的這個比例當作手牌的上界。 */
        const val DEFAULT_HAND_TOP: Double = 0.75

        /** 在空白處按住多久後顯示分差。 */
        val COMPARING_DELAY: Duration = 200.milliseconds

        /** 按住手牌後橫向移動超過多遠才算拖曳。 */
        const val ARRANGING_TOLERANCE: Double = 4.0
    }
}
