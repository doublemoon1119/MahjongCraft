package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.platform.TextureUtil
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.renderer.texture.MipmapGenerator
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL30

/**
 * 遊戲合併圖片的複本，可以把其中幾張換掉。
 *
 * - 模型以比例記錄圖片的位置，所以複本可以比原本大。放進比原本精細的圖片時，複本放大成 2 的次方倍以保留細節。
 * - 遊戲為遠處的東西準備了逐級縮小的圖片。複本放大時多準備幾級，沒有更換的圖片看起來與原本相同。
 * - 只在顯示卡上複製，不把圖片讀回記憶體。
 *
 * @property atlas 遊戲的合併圖片。
 */
internal class PreviewAtlasCopy(val atlas: TextureAtlas) : AutoCloseable {
    /** 原本的寬度。 */
    private val width: Int

    /** 原本的高度。 */
    private val height: Int

    /** 原本縮小圖片的最高級數。 */
    private val levels: Int

    /** 複本放大的次數，每次長寬各為兩倍。 */
    private var doublings = 0

    /** 複本的圖片編號。 */
    var id: Int
        private set

    init {
        atlas.bind()
        width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH)
        height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT)
        levels = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL)
        id = copy(source = atlas.id, sourceDoublings = 0, doublings = 0)
    }

    /**
     * 換掉幾張圖片。
     *
     * @param images 原本的圖片與要換成的內容，內容由呼叫端關閉。
     */
    fun put(images: Map<TextureAtlasSprite, NativeImage>) {
        val wanted = images.maxOfOrNull { (sprite, image) ->
            PreviewAtlasScale.doublings(
                originalWidth = sprite.contents().width(),
                originalHeight = sprite.contents().height(),
                width = image.width,
                height = image.height,
            )
        } ?: return
        val limit = PreviewAtlasScale.limit(width, height, RenderSystem.maxSupportedTextureSize())
        enlarge(minOf(wanted, limit))
        images.forEach { (sprite, image) -> put(sprite, image) }
    }

    override fun close() = TextureUtil.releaseTextureId(id)

    /**
     * 放大複本，保留已經換掉的圖片。已經夠大時不動作。
     *
     * @param target 放大的次數。
     */
    private fun enlarge(target: Int) {
        if (target <= doublings) return
        val previous = id
        id = copy(source = previous, sourceDoublings = doublings, doublings = target)
        doublings = target
        TextureUtil.releaseTextureId(previous)
    }

    /**
     * 換掉一張圖片與它逐級縮小的圖片。
     *
     * @param sprite 原本的圖片。
     * @param image 要換成的內容。
     */
    private fun put(sprite: TextureAtlasSprite, image: NativeImage) {
        val fitted = image.scaled(width = sprite.contents().width() shl doublings, height = sprite.contents().height() shl doublings)
        val mips = MipmapGenerator.generateMipLevels(arrayOf(fitted), levels + doublings)
        try {
            GlStateManager._bindTexture(id)
            mips.forEachIndexed { level, mip -> mip.upload(level, (sprite.x shl doublings) shr level, (sprite.y shl doublings) shr level, false) }
        } finally {
            mips.forEach(NativeImage::close)
        }
    }

    /**
     * 複製合併圖片的每一級。複本比來源大時，多出來的前幾級由來源最大的圖片放大。
     *
     * @param source 來源的圖片編號。
     * @param sourceDoublings 來源放大的次數。
     * @param doublings 複本放大的次數。
     * @return 複本的圖片編號。
     */
    private fun copy(source: Int, sourceDoublings: Int, doublings: Int): Int {
        val target = TextureUtil.generateTextureId()
        TextureUtil.prepareImage(target, levels + doublings, width shl doublings, height shl doublings)
        val previousFramebuffer = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
        val reading = GlStateManager.glGenFramebuffers()
        val writing = GlStateManager.glGenFramebuffers()
        try {
            RenderSystem.disableScissor()
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, reading)
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, writing)
            for (level in 0..levels + doublings) {
                val sourceLevel = (level - (doublings - sourceDoublings)).coerceAtLeast(0)
                GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, source, sourceLevel)
                GlStateManager._glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, target, level)
                GlStateManager._glBlitFrameBuffer(
                    0,
                    0,
                    (width shl sourceDoublings) shr sourceLevel,
                    (height shl sourceDoublings) shr sourceLevel,
                    0,
                    0,
                    (width shl doublings) shr level,
                    (height shl doublings) shr level,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_NEAREST,
                )
            }
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFramebuffer)
            GlStateManager._glDeleteFramebuffers(reading)
            GlStateManager._glDeleteFramebuffers(writing)
        }
        return target
    }
}
