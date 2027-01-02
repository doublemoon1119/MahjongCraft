package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneTarget
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.TextureFormat
import net.minecraft.client.renderer.texture.AbstractTexture

/**
 * 從離屏場景複製出來的頭像圖片。
 *
 * 場景圖片的第一列在下方，一般貼圖的第一列在上方，所以逐列反過來複製。
 *
 * @param source 已經畫好的場景。複製完即可釋放。
 */
internal class PortraitTexture(source: SceneTarget) : AbstractTexture() {
    init {
        val device = RenderSystem.getDevice()
        val image = device.createTexture(
            "MahjongCraft character portrait",
            GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_TEXTURE_BINDING,
            TextureFormat.RGBA8,
            source.width,
            source.height,
            1,
            1,
        )
        texture = image
        textureView = device.createTextureView(image)
        val encoder = device.createCommandEncoder()
        for (row in 0 until source.height) {
            encoder.copyTextureToTexture(source.colorView.texture(), image, 0, 0, source.height - 1 - row, 0, row, source.width, 1)
        }
    }
}
