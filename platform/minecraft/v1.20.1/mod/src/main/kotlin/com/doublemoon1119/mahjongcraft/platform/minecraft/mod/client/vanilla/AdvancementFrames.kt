package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgeKind
import net.minecraft.advancements.FrameType
import net.minecraft.resources.ResourceLocation

/** 進度外框的邊長。 */
const val ADVANCEMENT_FRAME_SIZE: Int = 26

/** 原版進度畫面的外框圖。 */
private val WIDGETS: ResourceLocation = resourceId("minecraft", "textures/gui/advancements/widgets.png")

/** 已取得的外框在圖中的上界。 */
private const val OBTAINED_TOP = 128

/**
 * 繪製原版已取得進度的外框。
 *
 * @param context 繪製上下文。
 * @param kind 種類。
 * @param x 左界。
 * @param y 上界。
 */
fun drawAdvancementFrame(context: GuiCanvas, kind: StatisticsBadgeKind, x: Int, y: Int) {
    val frame = when (kind) {
        StatisticsBadgeKind.CHALLENGE -> FrameType.CHALLENGE
        StatisticsBadgeKind.GOAL -> FrameType.GOAL
    }
    context.graphics.blit(WIDGETS, x, y, frame.texture, OBTAINED_TOP, ADVANCEMENT_FRAME_SIZE, ADVANCEMENT_FRAME_SIZE)
}
