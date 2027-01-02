package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgeKind
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier

/** 進度外框的邊長。 */
const val ADVANCEMENT_FRAME_SIZE: Int = 26

/** 已取得的挑戰外框。 */
private val CHALLENGE_FRAME: Identifier = resourceId("minecraft", "advancements/challenge_frame_obtained")

/** 已取得的目標外框。 */
private val GOAL_FRAME: Identifier = resourceId("minecraft", "advancements/goal_frame_obtained")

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
        StatisticsBadgeKind.CHALLENGE -> CHALLENGE_FRAME
        StatisticsBadgeKind.GOAL -> GOAL_FRAME
    }
    context.graphics.blitSprite(RenderPipelines.GUI_TEXTURED, frame, x, y, ADVANCEMENT_FRAME_SIZE, ADVANCEMENT_FRAME_SIZE)
}
