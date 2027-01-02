package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor.MouseHandlerAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Style
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player

/**
 * 經過原版的滑鼠處理送出一次按鍵的變化，與真正的滑鼠相同。
 *
 * @param client 用戶端。
 * @param button 滑鼠按鍵。
 * @param action 按下或放開。
 */
internal fun sendMouseButton(client: Minecraft, button: Int, action: Int) = (client.mouseHandler as MouseHandlerAccessor).`mahjongcraft$onPress`(client.window.window, button, action, 0)

/**
 * 按著滑鼠按鍵拖曳。
 *
 * @param mouseX 拖曳到的水平位置。
 * @param mouseY 拖曳到的垂直位置。
 * @param button 按著的按鍵。
 * @param dragX 水平移動的距離。
 * @param dragY 垂直移動的距離。
 * @return 有元件處理時為 true。
 */
fun GuiEventListener.dragMouse(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean = mouseDragged(mouseX, mouseY, button, dragX, dragY)

/**
 * 放開鍵盤按鍵。
 *
 * @param keyCode 按鍵代碼。
 * @param scanCode 掃描碼。
 * @param modifiers 同時按著的修飾鍵。
 * @return 有元件處理時為 true。
 */
fun GuiEventListener.releaseKey(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = keyReleased(keyCode, scanCode, modifiers)

/**
 * 建立已經填入文字的聊天畫面。
 *
 * @param text 輸入欄的文字。
 */
fun chatScreenWith(text: String): ChatScreen = ChatScreen(text)

/** 以目前的尺寸重新初始化畫面。 */
fun Screen.reinitialize(client: Minecraft) = init(client, width, height)

/** 像視窗改變大小時一樣，以目前的尺寸重新排列畫面。 */
fun Screen.relayout(client: Minecraft) = resize(client, width, height)

/**
 * 執行聊天訊息中一段文字的點擊動作，與在聊天畫面上點擊相同。
 *
 * @param style 這段文字的樣式。
 * @return 有動作可以執行時為 true。
 */
internal fun ChatScreen.clickMessage(style: Style): Boolean = handleComponentClicked(style)

/**
 * 以右鍵對實體互動。
 *
 * @param client 用戶端。
 * @param player 互動的玩家。
 * @param entity 互動的對象。
 */
fun interactWith(client: Minecraft, player: Player, entity: Entity) {
    client.gameMode?.interact(player, entity, InteractionHand.MAIN_HAND)
}
