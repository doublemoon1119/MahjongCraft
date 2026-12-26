package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

/**
 * 移到鏡頭前面的手牌在畫面的哪裡，按鈕與倒數以它對齊。
 *
 * @property top 手牌上緣的 GUI 垂直座標。
 * @property right 最右邊那張立牌右側的 GUI 水平座標，不含摸牌的位置。
 * @property drawnLeft 摸牌位置左側的 GUI 水平座標，不論目前有沒有摸到的牌。
 */
internal data class MouseModeHandArea(val top: Int, val right: Int, val drawnLeft: Int)
