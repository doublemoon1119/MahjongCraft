package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client.AbstractTextureAccessor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.platform.TextureUtil
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.AbstractTexture
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.renderer.texture.TextureAtlas
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.server.packs.resources.Resource
import net.minecraft.world.inventory.InventoryMenu
import java.io.IOException

/**
 * 在遊戲中代替物品、方塊與實體圖片。
 *
 * - 遊戲把物品與方塊的圖片合併成一張大圖。預覽使用它的複本，把新圖片蓋在原本的位置，模型因此可以照常使用。
 * - 直接以圖片檔案畫出的圖片，例如牌尺與操作面板上的牌，各自代替。
 */
internal class GamePreviewModelTextures : PreviewModelTextures {
    private val logger = mahjongCraftLogger(GamePreviewModelTextures::class)

    /** 合併圖片的複本。還沒有需要時為 null。 */
    private var atlasCopy: PreviewAtlasCopy? = null

    /** 直接以圖片檔案畫出的圖片，以及代替它們的圖片編號。 */
    private val standalone = mutableMapOf<AbstractTexture, Int>()

    override fun add(modelImages: Map<Identifier, Resource>, images: Map<Identifier, Resource>) {
        addModelImages(modelImages)
        val textures = Minecraft.getInstance().textureManager
        images.forEach { (file, resource) ->
            standalone.put(textures.getTexture(file), read(file, resource).use(::upload))?.let(TextureUtil::releaseTextureId)
        }
    }

    /**
     * 把圖片放進合併圖片的複本。遊戲沒有合併在內的圖片不會畫在模型上，不需要處理。
     *
     * @param images 圖片檔案的位置與內容。
     */
    private fun addModelImages(images: Map<Identifier, Resource>) {
        val atlas = Minecraft.getInstance().textureManager.getTexture(InventoryMenu.BLOCK_ATLAS) as TextureAtlas
        val sprites = mutableMapOf<TextureAtlasSprite, NativeImage>()
        try {
            images.forEach { (file, resource) ->
                val sprite = sprite(atlas, file) ?: return@forEach
                sprites[sprite] = read(file, resource, ::firstFrame)
            }
            if (sprites.isNotEmpty()) (atlasCopy ?: PreviewAtlasCopy(atlas).also { atlasCopy = it }).put(sprites)
        } finally {
            sprites.values.forEach(NativeImage::close)
        }
    }

    override fun draw(draw: () -> Unit) {
        val replacements = standalone + listOfNotNull(atlasCopy?.let { it.atlas to it.id })
        val originals = replacements.keys.associateWith(AbstractTexture::getId)
        replacements.forEach { (texture, id) -> texture.use(id) }
        try {
            draw()
        } finally {
            originals.forEach { (texture, id) -> texture.use(id) }
        }
    }

    override fun release() {
        atlasCopy?.close()
        atlasCopy = null
        standalone.values.forEach(TextureUtil::releaseTextureId)
        standalone.clear()
    }

    /**
     * 讀取一張圖片。
     *
     * @param file 圖片檔案的位置。
     * @param resource 圖片內容。
     * @param convert 讀取後的處理，收到的圖片由它負責關閉。
     * @return 圖片。圖片或動畫設定損壞時為紫黑格，與套用後相同。
     */
    private fun read(file: Identifier, resource: Resource, convert: (Resource, NativeImage) -> NativeImage = { _, image -> image }): NativeImage = try {
        convert(resource, resource.open().use(NativeImage::read))
    } catch (e: IOException) {
        logger.warn("Could not read {} from {} for the theme preview", file, resource.sourcePackId(), e)
        missingImage()
    }

    /**
     * 複製遊戲在圖片損壞時顯示的紫黑格。
     *
     * @return 新的圖片，由呼叫端關閉。
     */
    private fun missingImage(): NativeImage = checkNotNull(MissingTextureAtlasSprite.getTexture().pixels) { "The missing texture has no pixels" }
        .let { it.scaled(width = it.width, height = it.height) }

    /**
     * 從動畫圖片取出套用後先看到的一格。只有畫在模型上的圖片會播放動畫。
     *
     * @param resource 圖片檔案，提供動畫設定。
     * @param image 整張圖片。已經關閉，或就是傳回的圖片。
     * @return 要顯示的圖片。
     * @throws IOException 動畫設定損壞。
     */
    private fun firstFrame(resource: Resource, image: NativeImage): NativeImage {
        var result: NativeImage? = null
        try {
            val frame = PreviewFrame.first(resource, imageWidth = image.width, imageHeight = image.height)
                ?: throw IOException("The animation frame size does not fit the image")
            val isWhole = frame.width == image.width && frame.height == image.height
            return (if (isWhole) image else image.cut(frame)).also { result = it }
        } finally {
            if (result !== image) image.close()
        }
    }

    /**
     * 取出圖片的一格。
     *
     * @param frame 要取出的一格。
     * @return 新的圖片。
     */
    private fun NativeImage.cut(frame: PreviewFrame): NativeImage = scaled(
        sourceX = frame.x,
        sourceY = frame.y,
        sourceWidth = frame.width,
        sourceHeight = frame.height,
        width = frame.width,
        height = frame.height,
    )

    /**
     * 圖片在合併圖片中的位置。
     *
     * @param atlas 合併圖片。
     * @param file 圖片檔案的位置。
     * @return 位置。沒有合併在內時為 null。
     */
    private fun sprite(atlas: TextureAtlas, file: Identifier): TextureAtlasSprite? {
        val name = file.withPath { it.removePrefix("textures/").removeSuffix(".png") }
        return atlas.getSprite(name).takeIf { it.contents().name() == name }
    }

    /**
     * 建立一張獨立的圖片。
     *
     * @param image 圖片內容。
     * @return 圖片編號。
     */
    private fun upload(image: NativeImage): Int = TextureUtil.generateTextureId().also { id ->
        TextureUtil.prepareImage(id, image.width, image.height)
        image.upload(0, 0, 0, false)
    }

    /**
     * 改用另一張圖片，不釋放原本的圖片。
     *
     * @param id 圖片編號。
     */
    private fun AbstractTexture.use(id: Int) = (this as AbstractTextureAccessor).`mahjongcraft$setId`(id)
}
