package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.GpuTextureView
import com.mojang.blaze3d.textures.TextureFormat
import net.minecraft.client.renderer.ProjectionMatrixBuffer

/**
 * 一張可以畫上立體場景的透明圖片，有自己的深度。
 *
 * @property width 寬度，以像素計。
 * @property height 高度，以像素計。
 */
internal class SceneTarget(val width: Int, val height: Int) : AutoCloseable {
    /** 圖片內容。 */
    private val color: GpuTexture = RenderSystem.getDevice().createTexture(
        "MahjongCraft scene color",
        GpuTexture.USAGE_RENDER_ATTACHMENT or GpuTexture.USAGE_TEXTURE_BINDING or GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_COPY_SRC,
        TextureFormat.RGBA8,
        width,
        height,
        1,
        1,
    )

    /** 場景的深度。 */
    private val depth: GpuTexture = RenderSystem.getDevice().createTexture(
        "MahjongCraft scene depth",
        GpuTexture.USAGE_RENDER_ATTACHMENT or GpuTexture.USAGE_COPY_DST,
        TextureFormat.DEPTH32,
        width,
        height,
        1,
        1,
    )

    /** 供介面與複製使用的圖片內容。 */
    val colorView: GpuTextureView = RenderSystem.getDevice().createTextureView(color)

    /** 繪製時使用的深度。 */
    val depthView: GpuTextureView = RenderSystem.getDevice().createTextureView(depth)

    /** 這張圖片使用的投影矩陣。 */
    val projection = ProjectionMatrixBuffer("MahjongCraft scene")

    /** 清成完全透明，深度清成最遠。 */
    fun clear() = RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(color, 0, depth, 1.0)

    override fun close() {
        projection.close()
        colorView.close()
        depthView.close()
        color.close()
        depth.close()
    }
}
