package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.state.gui.GuiElementRenderState
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import org.joml.Matrix3x2f
import org.joml.Matrix4f
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 當成平面介面的一部分畫出的內容。只支援貼圖與文字，不計算光照。
 *
 * @property canvas 平面的繪製環境。
 */
internal class FlatWorldSink(private val canvas: GuiCanvas) : WorldSink {
    override fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit) {
        val vertices = RecordedVertices()
        draw(matrices.last(), vertices)
        if (vertices.count == 0) return
        val scissor = canvas.graphics.scissorStack.peek()
        val bounds = bounds(vertices).let { if (scissor == null) it else scissor.intersection(it) } ?: return
        val texture = checkNotNull(layer.state.getTextures()["Sampler0"]) { "Flat content needs a texture: $layer" }
        canvas.graphics.guiRenderState.addGuiElement(
            Element(vertices = vertices, textures = TextureSetup.singleTexture(texture.textureView, texture.sampler), scissor = scissor, bounds = bounds, canvas = canvas),
        )
    }

    override fun text(matrices: PoseStack, line: WorldText) {
        val pose = matrices.last().pose()
        if (line.outlineColor != 0) {
            for (offsetX in -1..1) {
                for (offsetY in -1..1) {
                    if (offsetX != 0 || offsetY != 0) addText(pose = pose, line = line, x = line.x + offsetX, y = line.y + offsetY, color = line.outlineColor)
                }
            }
        }
        addText(pose = pose, line = line, x = line.x, y = line.y, color = line.color)
    }

    override fun vanilla(submit: (SubmitNodeCollector) -> Unit) = error("Items, blocks and entities are drawn with scene, cameraScene or frontLit")

    /**
     * 加入一行文字。
     *
     * @param pose 目前的座標轉換。
     * @param line 文字。
     * @param x 左側位置。
     * @param y 上側位置。
     * @param color 這次使用的顏色。
     */
    private fun addText(pose: Matrix4f, line: WorldText, x: Float, y: Float, color: Int) {
        canvas.graphics.guiRenderState.addText(
            GuiTextRenderState(
                Minecraft.getInstance().font,
                line.text,
                Matrix3x2f(pose.m00(), pose.m01(), pose.m10(), pose.m11(), pose.m30(), pose.m31()).translate(x, y),
                0,
                0,
                canvas.applyTint(color),
                0,
                false,
                false,
                canvas.graphics.scissorStack.peek(),
            ),
        )
    }

    /**
     * 包住全部頂點的範圍。
     *
     * @param vertices 頂點，位置是畫面座標。
     * @return 以整數像素計的範圍。
     */
    private fun bounds(vertices: RecordedVertices): ScreenRectangle {
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        vertices.forEachPosition { x, y ->
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x)
            bottom = maxOf(bottom, y)
        }
        val x = floor(left).toInt()
        val y = floor(top).toInt()
        return ScreenRectangle(x, y, ceil(right).toInt() - x, ceil(bottom).toInt() - y)
    }

    /**
     * 交給原版介面繪製的一組圖形。
     *
     * @property vertices 頂點，位置是畫面座標。
     * @property textures 使用的貼圖。
     * @property scissor 裁切範圍。
     * @property bounds 圖形的範圍，原版用來決定疊放的先後。
     * @param canvas 提供目前著色的平面繪製環境。
     */
    private class Element(
        private val vertices: RecordedVertices,
        private val textures: TextureSetup,
        private val scissor: ScreenRectangle?,
        private val bounds: ScreenRectangle,
        canvas: GuiCanvas,
    ) : GuiElementRenderState {
        /** 加入當下的著色。 */
        private val tint = canvas.applyTint(-1)

        override fun buildVertices(vertexConsumer: VertexConsumer) = vertices.replay(if (tint == -1) vertexConsumer else TintedVertexConsumer(vertexConsumer, tint))

        override fun pipeline(): RenderPipeline = CanvasPipelines.FLAT_IMAGE

        override fun textureSetup(): TextureSetup = textures

        override fun scissorArea(): ScreenRectangle? = scissor

        override fun bounds(): ScreenRectangle = bounds
    }
}
