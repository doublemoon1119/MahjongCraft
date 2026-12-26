package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 游標是否在這個範圍內。
 *
 * @param mouseX 游標水平座標。
 * @param mouseY 游標垂直座標。
 * @return 在範圍內時為 true，右界與下界不算在內。
 */
internal fun ScreenRectangle.covers(mouseX: Double, mouseY: Double): Boolean = mouseX >= left() && mouseX < right() && mouseY >= top() && mouseY < bottom()

/**
 * 同時包住兩個範圍的最小範圍。
 *
 * @param other 另一個範圍。
 * @return 合起來的範圍。
 */
internal fun ScreenRectangle.enclosing(other: ScreenRectangle): ScreenRectangle {
    val left = minOf(left(), other.left())
    val top = minOf(top(), other.top())
    return ScreenRectangle(left, top, maxOf(right(), other.right()) - left, maxOf(bottom(), other.bottom()) - top)
}
