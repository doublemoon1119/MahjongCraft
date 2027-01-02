package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/**
 * [MahjongScreen] 的基底，讓畫面以相同的寫法繪製，並處理滑鼠按鍵與鍵盤。
 *
 * - 原版方法收到的事件，在不同 Minecraft 版本有不同的型別。畫面改為覆寫這裡的方法，由這個類別轉接到原版方法。
 * - 沒有處理的輸入要呼叫這裡的預設實作，交給原版與畫面中的元件。
 *
 * @param title 畫面標題。
 */
abstract class InputScreen(title: Component) : Screen(title) {
    /** 遊戲用戶端。畫面還沒打開時可能為 null。 */
    protected val gameClient: Minecraft? get() = minecraft

    /**
     * 畫出畫面。預設只畫原版的背景與元件。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    open fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) = super.render(context.graphics, mouseX, mouseY, delta)

    final override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) = render(GuiCanvas(graphics), mouseX, mouseY, delta)

    final override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseButtonPressed(mouseX, mouseY, button)

    final override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean = mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)

    final override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseButtonReleased(mouseX, mouseY, button)

    final override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = keyboardKeyPressed(keyCode, scanCode, modifiers)

    final override fun keyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = keyboardKeyReleased(keyCode, scanCode, modifiers)

    final override fun charTyped(chr: Char, modifiers: Int): Boolean = characterTyped(chr, modifiers)

    /**
     * 按下滑鼠按鍵。預設交給畫面中的元件處理。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鍵。
     * @return 已處理時為 true。
     */
    protected open fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean = super.mouseClicked(mouseX, mouseY, button)

    /**
     * 按住滑鼠按鍵移動。預設交給畫面中的元件處理。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鍵。
     * @param deltaX 水平移動量。
     * @param deltaY 垂直移動量。
     * @return 已處理時為 true。
     */
    protected open fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean = super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)

    /**
     * 放開滑鼠按鍵。預設交給畫面中的元件處理。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鍵。
     * @return 已處理時為 true。
     */
    protected open fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean = super.mouseReleased(mouseX, mouseY, button)

    /**
     * 按下鍵盤按鍵，包含按住時的重複觸發。預設由原版處理，例如關閉畫面與切換焦點。
     *
     * @param keyCode 按鍵代碼。
     * @param scanCode 鍵盤的掃描碼。
     * @param modifiers 同時按住的輔助鍵。
     * @return 已處理時為 true。
     */
    protected open fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = super.keyPressed(keyCode, scanCode, modifiers)

    /**
     * 放開鍵盤按鍵。預設交給取得焦點的元件處理。
     *
     * @param keyCode 按鍵代碼。
     * @param scanCode 鍵盤的掃描碼。
     * @param modifiers 同時按住的輔助鍵。
     * @return 已處理時為 true。
     */
    protected open fun keyboardKeyReleased(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = super.keyReleased(keyCode, scanCode, modifiers)

    /**
     * 輸入一個文字。預設交給取得焦點的元件處理。
     *
     * @param chr 輸入的文字。
     * @param modifiers 同時按住的輔助鍵。
     * @return 已處理時為 true。
     */
    protected open fun characterTyped(chr: Char, modifiers: Int): Boolean = super.charTyped(chr, modifiers)

    /** 畫面上有內容蓋住元件時為 true，這時不顯示元件的提示框。 */
    protected open val hidesTooltips: Boolean get() = false

    final override fun setTooltipForNextRenderPass(lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, focused: Boolean) {
        if (!hidesTooltips) super.setTooltipForNextRenderPass(lines, positioner, focused)
    }
}
