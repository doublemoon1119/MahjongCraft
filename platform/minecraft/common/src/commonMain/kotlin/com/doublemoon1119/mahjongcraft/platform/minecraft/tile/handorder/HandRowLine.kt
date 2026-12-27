package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector

/**
 * 整排立牌在世界中的位置。
 *
 * @property start 最左邊那一格的位置。
 * @property step 往右一格移動多少。
 */
data class HandRowLine(val start: DiceAnimationVector, val step: DiceAnimationVector) {
    /**
     * 畫面上的水平位置對應到第幾格。鏡頭要正對著手牌，整排牌離鏡頭一樣遠。
     *
     * @param shot 看著手牌的鏡頭。
     * @param right 畫面上的水平位置，以畫面中心為 0、右邊緣為 1。
     * @param aspect 畫面寬度除以高度。
     * @return 第幾格，最左邊為 0，兩格之間為小數。手牌在鏡頭後方時為 null。
     */
    fun columnAt(shot: CameraShot, right: Double, aspect: Double): Double? {
        val (first, _) = shot.screenPosition(start.x, start.y, start.z, aspect) ?: return null
        val (second, _) = shot.screenPosition(start.x + step.x, start.y + step.y, start.z + step.z, aspect) ?: return null
        return if (first == second) null else (right - first) / (second - first)
    }
}
