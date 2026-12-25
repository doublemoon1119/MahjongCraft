package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset

import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證傳統牌面資源包換掉每一種有圖案的內建牌面，並且能套用在同一個牌面模型上。 */
class TraditionalTileFacesResourceFilesTest {
    private val registry = MinecraftTileAssetRegistryImpl().apply {
        BuiltInMinecraftMahjongExtension.registerTileAssets(this)
        freeze()
    }

    /** 內建的牌面，不含沒有圖案的白板與表示未知的牌面。 */
    private val standardKeys: List<String> = registry.allTileAssetKeys().filterNot { "transparent" in it || it in KEPT_KEYS }

    @Test
    fun `every patterned face is replaced with an image of the same shape`() {
        standardKeys.forEach { key -> assertSameShape(key) }
    }

    @Test
    fun `every patterned transparent face is replaced together with its flat image`() {
        BuiltInMinecraftTileStyles.TRANSPARENT_TILES.filterNot { it.toAssetKey(registry) in KEPT_KEYS }.forEach { tile ->
            val key = BuiltInMinecraftTileStyles.transparentAssetKey(tile)
            assertSameShape(key)
            assertSameShape("${key}_preview")
        }
    }

    @Test
    fun `the tile body and the blank faces keep the look of the theme`() {
        (KEPT_KEYS + "cover").forEach { key -> assertNull(javaClass.getResource("$PACK/$FACES$key.png"), key) }
    }

    /**
     * 確認資源包的圖片與原本的圖片長寬比相同，模型的 UV 才會對齊。
     *
     * @param key 貼圖檔名中 `mahjong_tile_` 之後的部分。
     */
    private fun assertSameShape(key: String) {
        val original = image("/$FACES$key.png")
        val replaced = image("$PACK/$FACES$key.png")
        assertEquals(original.width * replaced.height, original.height * replaced.width, key)
    }

    private fun image(path: String) = assertNotNull(javaClass.getResourceAsStream(path)?.use(ImageIO::read), "Missing image $path")

    private companion object {
        const val PACK = "/resourcepacks/traditional_tile_faces"
        const val FACES = "assets/mahjongcraft/textures/item/mahjong_tile/mahjong_tile_"

        /** 沒有圖案可以更換的牌面。 */
        val KEPT_KEYS = listOf("white_dragon", "unknown")
    }
}
