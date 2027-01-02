package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.CommandSuggestionListState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.isChatTextClickable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client.ChatScreenAccessor
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import kotlin.math.floor

/**
 * 聊天畫面開著或以游標操作牌桌時，讓自動操作狀態 HUD 的每一列可以點擊。
 *
 * - 點一列：反轉那個自動操作。送出請求與成功時不發聊天訊息，失敗時在聊天欄說明原因，見 [AutomaticControlCommand.toggle]。
 * - 點剩餘項數摘要：打開設定畫面的自動操作分類。
 * - 滑鼠指著可點的列時，那一列在聊天欄之上再亮一次，並顯示點下去會做什麼。
 * - 聊天欄優先的位置不算 HUD 的：輸入框與聊天畫面上的其他控制項、聊天訊息中可以點的文字，以及指令補全清單展開時的整個畫面。
 *   這些位置不亮也不提示，點擊照原版交給聊天欄。
 *
 * @property renderer 提供正式 HUD 目前內容與位置。
 * @property command 反轉控制項並回饋結果。
 * @property configScreens 打開設定畫面的自動操作分類。
 */
class AutomaticControlStatusHudClicks(
    private val renderer: AutomaticControlStatusHudRenderer,
    private val command: AutomaticControlCommand,
    private val configScreens: AutomaticControlSettingsOpener,
) {
    /**
     * 登記畫面點擊與繪製事件。只能在 client entrypoint 呼叫一次。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onScreenMouseClick(::mouseClicked)
        events.onScreenRenderAfter(::renderHover)
    }

    /**
     * 一列在畫面上的中心點，供自動測試把游標放在那一列上。
     *
     * @param screen 目前的畫面。
     * @param controlId 控制項識別碼。
     * @return 這一列中心的 GUI 座標。HUD 沒有顯示或這一列沒有顯示時為 null。
     */
    fun rowCenter(screen: Screen, controlId: String): Pair<Int, Int>? {
        val panel = renderer.currentPanel(screen.width, screen.height) ?: return null
        val layout = panel.layout
        val placement = layout.placements.firstOrNull { it.rowIndex?.let(panel.rows::get)?.controlId == controlId } ?: return null
        val scale = layout.scale.toDouble()
        return floor(layout.bounds.left + (placement.x + placement.width / 2.0) * scale).toInt() to
            floor(layout.bounds.top + (placement.y + layout.textHeight / 2.0) * scale).toInt()
    }

    /**
     * 處理畫面的滑鼠按下。
     *
     * @param screen 收到按下的畫面。
     * @param mouseX 滑鼠的 GUI X 座標。
     * @param mouseY 滑鼠的 GUI Y 座標。
     * @param button 按下的滑鼠鍵。
     * @return 點到 HUD 的一列並已處理時為 true。
     */
    private fun mouseClicked(screen: Screen, mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false
        val target = target(screen, mouseX, mouseY) ?: return false
        val client = Minecraft.getInstance()
        client.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
        val row = target.row
        if (row == null) configScreens.openAutomatic() else command.toggle(row.controlId)
        return true
    }

    /**
     * 在畫面最上層亮起滑鼠指著的列，並顯示點下去會做什麼。
     *
     * @param screen 剛畫完的畫面。
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的 GUI X 座標。
     * @param mouseY 滑鼠的 GUI Y 座標。
     */
    private fun renderHover(screen: Screen, context: GuiCanvas, mouseX: Int, mouseY: Int) {
        val target = target(screen, mouseX.toDouble(), mouseY.toDouble()) ?: return
        val layout = target.layout
        val placement = target.placement
        val scale = layout.scale.toDouble()
        context.fill(
            left = floor(layout.bounds.left + placement.x * scale).toInt(),
            top = floor(layout.bounds.top + placement.y * scale).toInt(),
            right = floor(layout.bounds.left + (placement.x + placement.width) * scale).toInt(),
            bottom = floor(layout.bounds.top + (placement.y + layout.textHeight) * scale).toInt(),
            color = HOVER_COLOR,
        )
        context.renderTooltip(Minecraft.getInstance().font, hint(target.row), mouseX, mouseY)
    }

    /**
     * 找出滑鼠指到、而且歸 HUD 處理的一列。
     *
     * @param screen 目前的畫面。
     * @param mouseX 滑鼠的 GUI X 座標。
     * @param mouseY 滑鼠的 GUI Y 座標。
     * @return 指到的列。不是上述畫面、HUD 沒有顯示、沒有指到或該位置歸聊天欄時為 null。
     */
    private fun target(screen: Screen, mouseX: Double, mouseY: Double): Target? {
        if (screen is ChatScreen) {
            if (chatOwns(screen, mouseX, mouseY)) return null
        } else if (screen !is TableOperationScreen) {
            return null
        }
        val panel = renderer.currentPanel(screen.width, screen.height) ?: return null
        val placement = panel.layout.placementAt(mouseX, mouseY) ?: return null
        return Target(layout = panel.layout, placement = placement, row = placement.rowIndex?.let(panel.rows::get))
    }

    /**
     * 這個位置是否歸聊天欄處理。
     *
     * @param screen 聊天畫面。
     * @param mouseX 滑鼠的 GUI X 座標。
     * @param mouseY 滑鼠的 GUI Y 座標。
     * @return 指令補全清單展開、指著聊天畫面的控制項或聊天訊息中可以點的文字時為 true。
     */
    private fun chatOwns(screen: ChatScreen, mouseX: Double, mouseY: Double): Boolean {
        val suggestions = (screen as ChatScreenAccessor).`mahjongcraft$commandSuggestions`() as CommandSuggestionListState
        if (suggestions.mahjongcraftSuggestionListVisible()) return true
        if (screen.children().any { it.isMouseOver(mouseX, mouseY) }) return true
        return Minecraft.getInstance().isChatTextClickable(mouseX, mouseY)
    }

    /**
     * 滑鼠指著一列時的提示。
     *
     * @param row 指著的狀態列。剩餘項數摘要為 null。
     * @return 點下去會做什麼。
     */
    private fun hint(row: AutomaticControlStatusRow?): Component = when {
        row == null -> Component.translatable(MinecraftClientConfigScreenKeys.HUD_AUTOMATIC_CONTROL_CLICK_MORE)
        row.forced -> Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_FORCED, row.label)
        row.enabled -> Component.translatable(MinecraftClientConfigScreenKeys.HUD_AUTOMATIC_CONTROL_CLICK_DISABLE, row.label)
        else -> Component.translatable(MinecraftClientConfigScreenKeys.HUD_AUTOMATIC_CONTROL_CLICK_ENABLE, row.label)
    }

    /**
     * 滑鼠指到的列。
     *
     * @property layout 目前的 HUD 佈局。
     * @property placement 指到的列的位置。
     * @property row 指到的狀態列。剩餘項數摘要為 null。
     */
    private data class Target(
        val layout: AutomaticControlStatusHudLayout,
        val placement: AutomaticControlStatusPlacement,
        val row: AutomaticControlStatusRow?,
    )

    private companion object {
        /** 滑鼠指著的列疊上的半透明白色。 */
        const val HOVER_COLOR: Int = 0x40FFFFFF
    }
}
