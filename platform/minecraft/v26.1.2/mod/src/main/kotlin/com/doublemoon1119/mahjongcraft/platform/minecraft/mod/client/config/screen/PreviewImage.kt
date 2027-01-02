package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.GpuTextureView
import com.mojang.blaze3d.textures.TextureFormat

/**
 * 主題預覽自己建立、在繪製期間代替遊戲圖片的圖片。
 *
 * @param width 寬度。
 * @param height 高度。
 * @param levels 連同原尺寸，逐級縮小的圖片共有幾級。
 */
internal class PreviewImage(width: Int, height: Int, levels: Int) : AutoCloseable {
    /** 圖片內容。 */
    val texture: GpuTexture = RenderSystem.getDevice().createTexture(
        "MahjongCraft theme preview",
        GpuTexture.USAGE_RENDER_ATTACHMENT or GpuTexture.USAGE_TEXTURE_BINDING or GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_COPY_SRC,
        TextureFormat.RGBA8,
        width,
        height,
        1,
        levels,
    )

    /** 供繪製使用的圖片內容。 */
    val view: GpuTextureView = RenderSystem.getDevice().createTextureView(texture)

    override fun close() {
        view.close()
        texture.close()
    }
}
