package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import kotlin.math.roundToInt

/**
 * 移到鏡頭前面的手牌在畫面的哪裡，按鈕與倒數以它對齊。
 *
 * @property top 手牌上緣的 GUI 垂直座標。
 * @property right 最右邊那張立牌右側的 GUI 水平座標，不含摸牌的位置。
 * @property drawnLeft 摸牌位置左側的 GUI 水平座標，不論目前有沒有摸到的牌。
 */
internal data class MouseModeHandArea(val top: Int, val right: Int, val drawnLeft: Int) {
    /** 換算的入口。 */
    companion object {
        /**
         * 把手牌在畫面上的比例換算成 GUI 座標。
         *
         * @param hand 移到鏡頭前面的手牌。
         * @param width 畫面寬度。
         * @param height 畫面高度。
         * @return 手牌在畫面的哪裡。
         */
        fun of(hand: HandCloseUp, width: Int, height: Int): MouseModeHandArea = MouseModeHandArea(
            top = ((1 - hand.top) / 2 * height).roundToInt(),
            right = ((1 + hand.standingRight) / 2 * width).roundToInt(),
            drawnLeft = ((1 + hand.drawnLeft) / 2 * width).roundToInt(),
        )
    }
}
