package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setNormal
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.texture.OverlayTexture
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.sqrt

/** 展示演出共用的細長四邊形與貼圖頂點。 */
internal object ShowcaseQuads {
    /**
     * 沿兩點之間繪製帶有貼圖座標與光照的窄四邊形。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param normal 轉換頂點法線的姿勢。
     * @param start 線段起點。
     * @param end 線段終點。
     * @param width 四邊形半寬。
     * @param alpha 頂點透明度。
     * @param light 頂點光照值。
     * @param color RGB 顏色。
     */
    fun texturedThinQuad(buffer: VertexConsumer, matrix: Matrix4f, normal: PoseStack.Pose, start: Vector3f, end: Vector3f, width: Double, alpha: Int, light: Int, color: Int) {
        val dx = end.x - start.x
        val dz = end.z - start.z
        val length = sqrt((dx * dx + dz * dz).toDouble()).coerceAtLeast(0.0001)
        val ox = (-dz / length * width).toFloat()
        val oz = (dx / length * width).toFloat()
        fun vertex(point: Vector3f, sideX: Float, sideZ: Float, u: Float, v: Float) {
            buffer.addVertex(matrix, point.x + sideX, point.y, point.z + sideZ)
                .setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, alpha.coerceIn(0, 255))
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(normal, 0.0f, 1.0f, 0.0f)
                .finishVertex()
        }
        vertex(start, -ox, -oz, 0.0f, 1.0f)
        vertex(start, ox, oz, 1.0f, 1.0f)
        vertex(end, ox, oz, 1.0f, 0.0f)
        vertex(end, -ox, -oz, 0.0f, 0.0f)
    }

    /**
     * 在兩點之間繪製純色窄四邊形，並輸出正反兩面。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param ax 起點 X 座標。
     * @param ay 起點 Y 座標。
     * @param az 起點 Z 座標。
     * @param bx 終點 X 座標。
     * @param by 終點 Y 座標。
     * @param bz 終點 Z 座標。
     * @param width 線段半寬。
     * @param alpha 頂點透明度。
     * @param color ARGB 顏色，預設為暖金色。
     */
    fun thinQuad(buffer: VertexConsumer, matrix: Matrix4f, ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, width: Double, alpha: Int, color: Int = 0xFFFFDC64.toInt()) {
        val dx = bx - ax
        val dz = bz - az
        val length = kotlin.math.sqrt(dx * dx + dz * dz).coerceAtLeast(0.0001)
        val ox = -dz / length * width
        val oz = dx / length * width
        listOf(
            doubleArrayOf(ax - ox, ay, az - oz),
            doubleArrayOf(ax + ox, ay, az + oz),
            doubleArrayOf(bx + ox, by, bz + oz),
            doubleArrayOf(bx - ox, by, bz - oz),
            doubleArrayOf(bx - ox, by, bz - oz),
            doubleArrayOf(bx + ox, by, bz + oz),
            doubleArrayOf(ax + ox, ay, az + oz),
            doubleArrayOf(ax - ox, ay, az - oz),
        ).forEach { point ->
            buffer.addVertex(matrix, point[0].toFloat(), point[1].toFloat(), point[2].toFloat())
                .setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, alpha.coerceIn(0, 255)).finishVertex()
        }
    }

    /**
     * 輸出帶 UV、法線與光照的單一貼圖頂點。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param normal 轉換頂點法線的姿勢。
     * @param x 頂點 X 座標。
     * @param y 頂點 Y 座標。
     * @param z 頂點 Z 座標。
     * @param u 貼圖 U 座標。
     * @param v 貼圖 V 座標。
     * @param light 頂點光照值。
     * @param alpha 透明度比例。
     * @param color RGB 顏色，預設為白色。
     */
    fun texturedVertex(buffer: VertexConsumer, matrix: Matrix4f, normal: PoseStack.Pose, x: Float, y: Float, z: Float, u: Float, v: Float, light: Int, alpha: Double, color: Int = 0xFFFFFF) {
        buffer.addVertex(matrix, x, y, z).setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, (alpha * 255).toInt()).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal, 0f, 0f, 1f).finishVertex()
    }
}
