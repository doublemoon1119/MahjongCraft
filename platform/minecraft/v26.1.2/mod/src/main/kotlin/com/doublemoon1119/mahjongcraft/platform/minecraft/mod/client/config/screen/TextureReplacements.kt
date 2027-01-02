package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client.AbstractTextureAccessor
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.GpuTextureView
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.renderer.texture.TextureAtlasSprite

/** 在一段繪製期間代替遊戲的圖片。 */
internal class TextureReplacements : AutoCloseable {
    /** 合併圖片的複本。 */
    private val atlasCopies = mutableMapOf<TextureAtlas, PreviewAtlasCopy>()

    /** 直接以圖片檔案畫出的圖片，以及代替它們的圖片。 */
    private val standalone = mutableMapOf<AbstractTexture, PreviewImage>()

    /**
     * 代替一張獨立的圖片。
     *
     * @param texture 遊戲的圖片。
     * @param image 新的內容，由呼叫端關閉。
     */
    fun put(texture: AbstractTexture, image: NativeImage) {
        standalone.put(texture, upload(image))?.close()
    }

    /**
     * 代替合併圖片中的幾張圖片。
     *
     * @param atlas 遊戲的合併圖片。
     * @param images 原本的圖片與新的內容，內容由呼叫端關閉。
     */
    fun put(atlas: TextureAtlas, images: Map<TextureAtlasSprite, NativeImage>) = atlasCopies.getOrPut(atlas) { PreviewAtlasCopy(atlas) }.put(images)

    /**
     * 以新的圖片執行一段繪製，結束後換回原本的圖片。
     *
     * @param draw 要執行的繪製。
     */
    fun draw(draw: () -> Unit) {
        val replacements = standalone + atlasCopies.mapValues { it.value.image }
        val originals = replacements.keys.associateWith { it.texture to it.textureView }
        replacements.forEach { (texture, image) -> texture.use(image.texture, image.view) }
        try {
            draw()
        } finally {
            originals.forEach { (texture, original) -> texture.use(original.first, original.second) }
        }
    }

    /** 釋放全部新的圖片，之後使用遊戲的圖片。 */
    override fun close() {
        atlasCopies.values.forEach(PreviewAtlasCopy::close)
        atlasCopies.clear()
        standalone.values.forEach(PreviewImage::close)
        standalone.clear()
    }

    /**
     * 建立一張獨立的圖片。
     *
     * @param image 圖片內容。
     * @return 新的圖片。
     */
    private fun upload(image: NativeImage): PreviewImage {
        val result = PreviewImage(width = image.width, height = image.height, levels = 1)
        var isUploaded = false
        try {
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(result.texture, image)
            isUploaded = true
        } finally {
            if (!isUploaded) result.close()
        }
        return result
    }

    /**
     * 改用另一張圖片，不釋放原本的圖片。
     *
     * @param texture 圖片內容。
     * @param view 供繪製使用的圖片內容。
     */
    private fun AbstractTexture.use(texture: GpuTexture, view: GpuTextureView) {
        this as AbstractTextureAccessor
        `mahjongcraft$setTexture`(texture)
        `mahjongcraft$setTextureView`(view)
    }
}
