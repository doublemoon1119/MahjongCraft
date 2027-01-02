package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client.AbstractTextureAccessor
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.platform.TextureUtil
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.renderer.texture.TextureAtlasSprite

/** 在一段繪製期間代替遊戲的圖片。 */
internal class TextureReplacements : AutoCloseable {
    /** 合併圖片的複本。還沒有需要時為 null。 */
    private var atlasCopy: PreviewAtlasCopy? = null

    /** 直接以圖片檔案畫出的圖片，以及代替它們的圖片編號。 */
    private val standalone = mutableMapOf<AbstractTexture, Int>()

    /**
     * 代替一張獨立的圖片。
     *
     * @param texture 遊戲的圖片。
     * @param image 新的內容，由呼叫端關閉。
     */
    fun put(texture: AbstractTexture, image: NativeImage) {
        standalone.put(texture, upload(image))?.let(TextureUtil::releaseTextureId)
    }

    /**
     * 代替合併圖片中的幾張圖片。
     *
     * @param atlas 遊戲的合併圖片。
     * @param images 原本的圖片與新的內容，內容由呼叫端關閉。
     */
    fun put(atlas: TextureAtlas, images: Map<TextureAtlasSprite, NativeImage>) = (atlasCopy ?: PreviewAtlasCopy(atlas).also { atlasCopy = it }).put(images)

    /**
     * 以新的圖片執行一段繪製，結束後換回原本的圖片。
     *
     * @param draw 要執行的繪製。
     */
    fun draw(draw: () -> Unit) {
        val replacements = standalone + listOfNotNull(atlasCopy?.let { it.atlas to it.id })
        val originals = replacements.keys.associateWith(AbstractTexture::getId)
        replacements.forEach { (texture, id) -> texture.use(id) }
        try {
            draw()
        } finally {
            originals.forEach { (texture, id) -> texture.use(id) }
        }
    }

    /** 釋放全部新的圖片，之後使用遊戲的圖片。 */
    override fun close() {
        atlasCopy?.close()
        atlasCopy = null
        standalone.values.forEach(TextureUtil::releaseTextureId)
        standalone.clear()
    }

    /**
     * 建立一張獨立的圖片。
     *
     * @param image 圖片內容。
     * @return 圖片編號。
     */
    private fun upload(image: NativeImage): Int {
        val id = TextureUtil.generateTextureId()
        var isUploaded = false
        try {
            TextureUtil.prepareImage(id, image.width, image.height)
            image.upload(0, 0, 0, false)
            isUploaded = true
        } finally {
            if (!isUploaded) TextureUtil.releaseTextureId(id)
        }
        return id
    }

    /**
     * 改用另一張圖片，不釋放原本的圖片。
     *
     * @param id 圖片編號。
     */
    private fun AbstractTexture.use(id: Int) = (this as AbstractTextureAccessor).`mahjongcraft$setId`(id)
}
