package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.matchesKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.matchesMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftHudKeys
import net.minecraft.network.chat.Component

/**
 * 透明且不暫停遊戲的權威操作選擇介面，內容由 [DecisionPanel] 負責。
 *
 * @param prompt 此畫面呈現的權威決策提示。
 * @param isReaction 是否為回應他家動作的決策。
 * @property controller 接收玩家操作的控制器。
 */
internal class PlayerDecisionScreen(
    prompt: PlayerDecisionPromptDto,
    isReaction: Boolean,
    private val controller: PlayerDecisionHudController,
) : MahjongScreen(Component.translatable(MinecraftHudKeys.ACTION_TITLE)) {
    /** 畫面中的操作面板，位置依玩家的設定。 */
    private val panel = DecisionPanel(prompt, isReaction, controller, ratioY = { controller.hudLayout().decisionPanelY })

    /** 畫面所呈現決策的識別碼，供生命週期協調器關閉過期畫面。 */
    val decisionKey: String
        get() = panel.decisionKey

    /** 讓多人遊戲與 integrated server 在畫面開啟時持續推進。 */
    override fun isPauseScreen(): Boolean = false

    override fun init() = panel.resize(width, height)

    /** Esc 只暫時收起，不提交 Pass。 */
    override fun onClose() = controller.dismiss(decisionKey)

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = panel.mouseScrolled(mouseX, mouseY, amount) || super.mouseWheelScrolled(mouseX, mouseY, amount)

    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = controller.onScreenInput { it.matchesKey(keyCode, scanCode) } || super.keyboardKeyPressed(keyCode, scanCode, modifiers)

    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean = controller.onScreenInput { it.matchesMouseButton(button) } || panel.mouseClicked(mouseX, mouseY, button)

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean = panel.mouseDragged(mouseX, button)

    override fun endPointerDrags() = panel.endPointerDrags()

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean = panel.mouseReleased(mouseX, mouseY, button)

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) = panel.render(context, mouseX, mouseY, delta)
}
