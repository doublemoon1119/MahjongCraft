package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import net.minecraft.client.gui.GuiGraphics
import org.joml.Vector3f
import kotlin.math.roundToInt

/**
 * 依目前的平移與縮放開始裁切。原版的裁切範圍以畫面座標指定，不受平移與縮放影響。
 *
 * 結束時照常呼叫 [GuiGraphics.disableScissor]。
 *
 * @param left 左界。
 * @param top 上界。
 * @param right 右界（不含）。
 * @param bottom 下界（不含）。
 */
internal fun GuiGraphics.enablePoseScissor(left: Int, top: Int, right: Int, bottom: Int) {
    val pose = pose().last().pose()
    val start = pose.transformPosition(left.toFloat(), top.toFloat(), 0f, Vector3f())
    val end = pose.transformPosition(right.toFloat(), bottom.toFloat(), 0f, Vector3f())
    enableScissor(start.x.roundToInt(), start.y.roundToInt(), end.x.roundToInt(), end.y.roundToInt())
}
