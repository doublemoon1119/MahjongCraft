package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.mojang.blaze3d.textures.GpuTexture
import com.mojang.blaze3d.textures.GpuTextureView
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.MipmapGenerator
import net.minecraft.client.renderer.texture.MipmapStrategy
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import java.util.OptionalInt

/**
 * 遊戲合併圖片的複本，可以把其中幾張換掉。
 *
 * - 模型以比例記錄圖片的位置，所以複本可以比原本大。放進比原本精細的圖片時，複本放大成 2 的次方倍以保留細節。
 * - 遊戲為遠處的東西準備了逐級縮小的圖片。複本放大時多準備幾級，沒有更換的圖片看起來與原本相同。
 * - 只在顯示卡上複製，不把圖片讀回記憶體。
 *
 * @param atlas 遊戲的合併圖片。
 */
internal class PreviewAtlasCopy(atlas: TextureAtlas) : AutoCloseable {
    /** 原本的寬度。 */
    private val width = atlas.texture.getWidth(0)

    /** 原本的高度。 */
    private val height = atlas.texture.getHeight(0)

    /** 原本縮小圖片的最高級數。 */
    private val levels = atlas.texture.mipLevels - 1

    /** 複本放大的次數，每次長寬各為兩倍。 */
    private var doublings = 0

    /** 複本。 */
    var image: PreviewImage = copy(source = atlas.texture, sourceDoublings = 0, doublings = 0)
        private set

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
        val limit = PreviewAtlasScale.limit(width, height, RenderSystem.getDevice().maxTextureSize)
        enlarge(minOf(wanted, limit))
        images.forEach { (sprite, image) -> put(sprite, image) }
    }

    override fun close() = image.close()

    /**
     * 放大複本，保留已經換掉的圖片。已經夠大時不動作。
     *
     * @param target 放大的次數。
     */
    private fun enlarge(target: Int) {
        if (target <= doublings) return
        val previous = image
        image = copy(source = previous.texture, sourceDoublings = doublings, doublings = target)
        doublings = target
        previous.close()
    }

    /**
     * 換掉一張圖片與它逐級縮小的圖片。
     *
     * @param sprite 原本的圖片。
     * @param image 要換成的內容。
     */
    private fun put(sprite: TextureAtlasSprite, image: NativeImage) {
        val margin = sprite.padding shl doublings
        val fitted = image.scaled(width = sprite.contents().width() shl doublings, height = sprite.contents().height() shl doublings)
        val padded = if (margin == 0) fitted else fitted.use { it.withMargin(margin) }
        val mips = MipmapGenerator.generateMipLevels(sprite.contents().name(), arrayOf(padded), levels + doublings, MipmapStrategy.AUTO, 0f, padded.computeTransparency())
        try {
            val encoder = RenderSystem.getDevice().createCommandEncoder()
            mips.forEachIndexed { level, mip ->
                encoder.writeToTexture(
                    this.image.texture,
                    mip,
                    level,
                    0,
                    (sprite.x shl doublings) shr level,
                    (sprite.y shl doublings) shr level,
                    mip.width,
                    mip.height,
                    0,
                    0,
                )
            }
        } finally {
            mips.forEach(NativeImage::close)
        }
    }

    /**
     * 在四周加上一圈，顏色與最靠近的邊相同。遊戲的合併圖片以這一圈避免混到隔壁的圖片。
     *
     * @param margin 一圈的寬度。
     * @return 新的圖片。
     */
    private fun NativeImage.withMargin(margin: Int): NativeImage {
        val result = NativeImage(width + margin * 2, height + margin * 2, false)
        for (y in 0 until result.height) {
            for (x in 0 until result.width) result.setPixel(x, y, getPixel((x - margin).coerceIn(0, width - 1), (y - margin).coerceIn(0, height - 1)))
        }
        return result
    }

    /**
     * 複製合併圖片的每一級。複本比來源大時，多出來的前幾級由來源最大的圖片放大。
     *
     * @param source 來源的圖片。
     * @param sourceDoublings 來源放大的次數。
     * @param doublings 複本放大的次數。
     * @return 複本。
     */
    private fun copy(source: GpuTexture, sourceDoublings: Int, doublings: Int): PreviewImage {
        val target = PreviewImage(width = width shl doublings, height = height shl doublings, levels = levels + doublings + 1)
        for (level in 0..levels + doublings) {
            val sourceLevel = (level - (doublings - sourceDoublings)).coerceAtLeast(0)
            withLevels(source, sourceLevel, target.texture, level, ::drawWhole)
        }
        return target
    }

    /**
     * 取得兩張圖片各一級的檢視，用完釋放。
     *
     * @param source 來源的圖片。
     * @param sourceLevel 來源的級數。
     * @param target 要寫入的圖片。
     * @param targetLevel 要寫入的級數。
     * @param use 依序以來源與要寫入的檢視呼叫。
     */
    private inline fun withLevels(source: GpuTexture, sourceLevel: Int, target: GpuTexture, targetLevel: Int, use: (GpuTextureView, GpuTextureView) -> Unit) {
        val device = RenderSystem.getDevice()
        device.createTextureView(source, sourceLevel, 1).use { from -> device.createTextureView(target, targetLevel, 1).use { to -> use(from, to) } }
    }

    /**
     * 把一張圖片畫滿另一張，不混合顏色。
     *
     * @param source 來源。
     * @param target 要寫入的圖片。
     */
    private fun drawWhole(source: GpuTextureView, target: GpuTextureView) {
        RenderSystem.getDevice().createCommandEncoder().createRenderPass({ "MahjongCraft preview atlas" }, target, OptionalInt.empty()).use { pass ->
            pass.setPipeline(RenderPipelines.TRACY_BLIT)
            pass.bindTexture("InSampler", source, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
            pass.draw(0, 3)
        }
    }
}
