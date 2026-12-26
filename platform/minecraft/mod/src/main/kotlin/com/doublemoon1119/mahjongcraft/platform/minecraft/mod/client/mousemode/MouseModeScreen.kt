package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

/**
 * 滑鼠模式期間開著的透明畫面，讓游標可以自由移動。
 *
 * - 走路、蹲下、物品欄與切換視角等按鍵在畫面開著時不起作用。
 * - 聊天、指令與玩家列表的按鍵照常使用。聊天畫面關閉後由 [MouseModeController] 重新開啟這個畫面。
 * - 有動作可以選擇時在手牌右上方顯示按鈕。其餘的點擊都交給牌桌。
 *
 * @property controller 滑鼠模式。
 * @param decisions 提供可以選擇的動作與倒數。
 * @property info 畫面邊緣的資訊。
 * @param config 玩家設定的 HUD 位置。
 */
internal class MouseModeScreen(
    private val controller: MouseModeController,
    decisions: PlayerDecisionHudController,
    private val info: MouseModeInfoRenderer,
    config: () -> MouseModeHudLayoutConfig,
) : MahjongScreen(Component.translatable(MinecraftMouseModeKeys.TITLE)),
    TableOperationScreen {
    /** 操作按鈕與倒數。 */
    private val actions = MouseModeActionBar(decisions, config)

    override fun init() = updateActions()

    override fun tick() = updateActions()

    /** 是否以 F1 隱藏介面，與原版共用同一個開關。隱藏時看不見的按鈕與資訊框也不能點。 */
    private val hidesInterface: Boolean get() = minecraft?.options?.hideGui == true

    /** 是否還按著 F1。按住時系統會重複送出按鍵，放開之前只切換一次。 */
    private var holdsHideKey = false

    /** 更新操作按鈕。旁觀時只能看，沒有按鈕。 */
    private fun updateActions() {
        if (controller.isSpectating) actions.clear() else actions.update(width, height, controller.handArea(width, height))
    }

    override fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        if (!controller.isSpectating && !hidesInterface) actions.render(context, mouseX, mouseY, delta, controller.handArea(width, height))
        renderWidgets(context, mouseX, mouseY, delta)
    }

    /**
     * 一個動作的按鈕中心。
     *
     * @param token 動作的權威 token。
     * @return 按鈕中心的 GUI 座標。沒有顯示這個動作時為 null。
     */
    fun buttonCenter(token: String): Pair<Int, Int>? = actions.buttonCenter(token)

    override fun pointsAtTable(mouseX: Double, mouseY: Double): Boolean = hidesInterface || !actions.contains(mouseX, mouseY) && !info.covers(mouseX, mouseY)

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

    override fun keyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_F1) holdsHideKey = false
        val playerList = minecraft?.options?.keyPlayerList
        if (playerList?.matches(keyCode, scanCode) == true) playerList.isDown = false
        return super.keyReleased(keyCode, scanCode, modifiers)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val client = minecraft
        if (client != null && controller.toggleKey.matchesMouse(button)) {
            controller.toggle(client)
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
        controller.zoomBy(amount)
        return true
    }

    /** 按 Esc 關閉畫面就是離開滑鼠模式。 */
    override fun onClose() {
        controller.leave()
        super.onClose()
    }

    override fun removed() {
        minecraft?.options?.keyPlayerList?.isDown = false
    }

    override fun isPauseScreen(): Boolean = false
}
