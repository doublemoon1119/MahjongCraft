package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.EntityRenderDispatcher
import org.joml.Quaternionf
import org.joml.Quaternionfc
import kotlin.math.PI

/**
 * 面向鏡頭的轉向。
 *
 * - 套用後，以 `(-s, -s, s)` 縮放的平面正面朝向鏡頭，文字由左至右。
 * - 原版鏡頭轉向背對這樣的平面，所以再繞垂直軸轉半圈。
 *
 * @return 新的轉向。之後改動它不影響繪製器。
 */
@Suppress("UnusedReceiverParameter")
fun EntityRenderDispatcher.cameraFacingRotation(): Quaternionf = cameraFacingRotation(Minecraft.getInstance().gameRenderer.gameRenderState.levelRenderState.cameraRenderState.orientation)

/**
 * 原版鏡頭轉向對應的面向鏡頭轉向。
 *
 * @param orientation 原版的鏡頭轉向。
 * @return 新的面向鏡頭轉向。不改動傳入的轉向。
 */
internal fun cameraFacingRotation(orientation: Quaternionfc): Quaternionf = Quaternionf(orientation).rotateY(PI.toFloat())
