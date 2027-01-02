package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldLayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setNormal
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerPosture
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.client.renderer.texture.OverlayTexture

/** 畫出一支牌尺，不需要實體，也不需要在世界中。 */
object MahjongRulerModel {
    /** 牌尺的純白貼圖。 */
    val TEXTURE: Identifier = resourceId(MinecraftModMetadata.MOD_ID, "textures/entity/mahjong_ruler.png")

    /** 長邊的一端。 */
    private val X0: Float = (-MahjongRulerDimensions.LENGTH / 2.0).toFloat()

    /** 長邊的另一端。 */
    private val X1: Float = (MahjongRulerDimensions.LENGTH / 2.0).toFloat()

    /** 底面。 */
    private const val Y0: Float = 0.0f

    /** 每個面四個角的貼圖座標。 */
    private val FACE_UVS: List<Pair<Float, Float>> = listOf(0f to 0f, 0f to 1f, 1f to 1f, 1f to 0f)

    /** 紅色通道在打包顏色中的位移。 */
    private const val RED_SHIFT: Int = 16

    /** 綠色通道在打包顏色中的位移。 */
    private const val GREEN_SHIFT: Int = 8

    /** 單一顏色通道的遮罩。 */
    private const val CHANNEL_MASK: Int = 0xFF

    /**
     * 畫出一支牌尺。
     *
     * @param color 顏色。
     * @param posture 擺法。
     * @param yaw 水平朝向。
     * @param matrices 目前模型矩陣，原點在牌尺底面中心。
     * @param canvas 繪製環境。
     * @param light 光照。
     */
    fun render(
        color: MahjongRulerColor,
        posture: MahjongRulerPosture,
        yaw: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        matrices.pushPose()
        matrices.mulPose(Axis.YP.rotationDegrees(-yaw))
        val rgb = MahjongRulerTint.rgb(color)
        canvas.geometry(matrices, WorldLayers.entityTranslucentCull(TEXTURE)) { pose, buffer ->
            RulerCuboid(
                top = MahjongRulerDimensions.height(posture).toFloat(),
                halfWidth = (MahjongRulerDimensions.width(posture) / 2.0).toFloat(),
                consumer = buffer,
                entry = pose,
                red = (rgb shr RED_SHIFT) and CHANNEL_MASK,
                green = (rgb shr GREEN_SHIFT) and CHANNEL_MASK,
                blue = rgb and CHANNEL_MASK,
                alpha = MahjongRulerTint.alpha(color),
                light = light,
            ).draw()
        }
        matrices.popPose()
    }

    /**
     * 一次繪製用的長方條。六個面都以外側為正面。
     *
     * @property top 頂面高度。
     * @property halfWidth 與長邊垂直的半寬。
     * @property consumer 寫入頂點的緩衝。
     * @property entry 目前的變換矩陣。
     * @property red 紅色通道。
     * @property green 綠色通道。
     * @property blue 藍色通道。
     * @property alpha 不透明度。
     * @property light 光照值。
     */
    private class RulerCuboid(
        val top: Float,
        val halfWidth: Float,
        val consumer: VertexConsumer,
        val entry: PoseStack.Pose,
        val red: Int,
        val green: Int,
        val blue: Int,
        val alpha: Int,
        val light: Int,
    ) {
        /** 依序畫出六個面。 */
        fun draw() {
            val y1 = top
            val z0 = -halfWidth
            val z1 = halfWidth
            face(0f, 1f, 0f, listOf(Triple(X0, y1, z0), Triple(X0, y1, z1), Triple(X1, y1, z1), Triple(X1, y1, z0)))
            face(0f, -1f, 0f, listOf(Triple(X0, Y0, z0), Triple(X1, Y0, z0), Triple(X1, Y0, z1), Triple(X0, Y0, z1)))
            face(0f, 0f, -1f, listOf(Triple(X0, Y0, z0), Triple(X0, y1, z0), Triple(X1, y1, z0), Triple(X1, Y0, z0)))
            face(0f, 0f, 1f, listOf(Triple(X0, Y0, z1), Triple(X1, Y0, z1), Triple(X1, y1, z1), Triple(X0, y1, z1)))
            face(-1f, 0f, 0f, listOf(Triple(X0, Y0, z0), Triple(X0, Y0, z1), Triple(X0, y1, z1), Triple(X0, y1, z0)))
            face(1f, 0f, 0f, listOf(Triple(X1, Y0, z0), Triple(X1, y1, z0), Triple(X1, y1, z1), Triple(X1, Y0, z1)))
        }

        /**
         * 畫一個面。
         *
         * @param normalX 法向量 X。
         * @param normalY 法向量 Y。
         * @param normalZ 法向量 Z。
         * @param corners 從外側看逆時針排列的四個角。
         */
        private fun face(normalX: Float, normalY: Float, normalZ: Float, corners: List<Triple<Float, Float, Float>>) {
            corners.zip(FACE_UVS).forEach { (corner, uv) ->
                consumer.addVertex(entry.pose(), corner.first, corner.second, corner.third)
                    .setColor(red, green, blue, alpha)
                    .setUv(uv.first, uv.second)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(entry, normalX, normalY, normalZ)
                    .finishVertex()
            }
        }
    }
}
