package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.uuid.Uuid

/**
 * 在牌桌上按下滑鼠時指著的東西。放開時仍然相同才算點了一次，移到別處放開就是取消。
 *
 * @property settlement 是否按在結算畫面上。
 * @property tileEntityId 指著的牌的實體識別碼。指著空白處時為 null。
 * @property decisionKey 按下時的決策。期間換了決策，放開時就不再打出或選取。
 */
internal data class MouseModePress(val settlement: Boolean, val tileEntityId: Uuid?, val decisionKey: String?) {
    /** 是否按在牌桌的空白處。 */
    val isBlank: Boolean get() = !settlement && tileEntityId == null
}
