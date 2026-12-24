package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.FakeResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.Resource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證未套用主題的物品與方塊圖片從準備到釋放。 */
class ThemePreviewModelsTest {
    /** 目前使用木紋主題。 */
    private val packs = FakeResourcePackSelection(listOf("vanilla", "wood"))

    /** 記錄要求代替的圖片。 */
    private val textures = FakeTextures()

    /** 遊戲目前使用的檔案。 */
    private val current = mutableMapOf(
        STATE to ("mod" to """{"model":"mahjongcraft:table"}"""),
        MODEL to ("mod" to """{"textures":{"felt":"mahjongcraft:felt","wood":"mahjongcraft:wood"}}"""),
        FELT to ("mod" to "green"),
        WOOD to ("mod" to "brown"),
    )

    /** 受測的預覽圖片。 */
    private val models = ThemePreviewModels(ThemeSwitcher(packs), { fakeResources(current) }, textures)

    /** 只代替主題提供的圖片，其他照常使用遊戲的圖片。 */
    @Test
    fun `replaces only the images the theme provides`() {
        choose(FELT to ("bamboo" to "yellow"))
        val state = models.prepare(TABLE)

        assertTrue(state.isVisible)
        assertEquals(setOf(STATE, MODEL, FELT, WOOD), state.files)
        assertEquals(mapOf(FELT to "bamboo"), textures.held)
    }

    /** 主題更換了模型時，套用前看不到，也不代替圖片。 */
    @Test
    fun `a changed model is not visible before applying`() {
        choose(MODEL to ("bamboo" to """{"textures":{"felt":"mahjongcraft:round"}}"""), FELT to ("bamboo" to "yellow"))
        val state = models.prepare(TABLE)

        assertFalse(state.isVisible)
        assertTrue(resourceId("mahjongcraft", "textures/round.png") in state.files)
        assertEquals(emptyMap(), textures.held)
    }

    /** 主題附上內容相同的模型時，仍然可以在套用前看到。 */
    @Test
    fun `an identical model stays visible`() {
        choose(MODEL to ("bamboo" to current.getValue(MODEL).second))
        assertTrue(models.prepare(TABLE).isVisible)
    }

    /** 不由模型指定的圖片也會代替。 */
    @Test
    fun `replaces images outside the models`() {
        val ruler = resourceId("mahjongcraft", "textures/entity/ruler.png")
        current[ruler] = "mod" to "white"
        choose(ruler to ("bamboo" to "yellow"))
        models.prepare(ThemePreviewContent(images = setOf(ruler)))
        assertEquals(mapOf(ruler to "bamboo"), textures.heldImages)
    }

    /** 先畫在模型上的圖片，之後直接畫出時仍然要代替。 */
    @Test
    fun `an image is replaced both on models and by itself`() {
        choose(FELT to ("bamboo" to "yellow"))
        models.prepare(TABLE)
        models.prepare(ThemePreviewContent(images = setOf(FELT)))
        assertEquals(mapOf(FELT to "bamboo"), textures.held)
        assertEquals(mapOf(FELT to "bamboo"), textures.heldImages)
    }

    /** 同一個主題的兩頁用到相同的圖片時只處理一次，換主題後重新處理。 */
    @Test
    fun `an image is prepared once for each choice`() {
        choose(FELT to ("bamboo" to "yellow"))
        models.prepare(TABLE)
        models.prepare(TABLE)
        assertEquals(listOf(FELT), textures.added)

        choose(FELT to ("bamboo" to "yellow"))
        assertEquals(emptyMap(), textures.held)
        models.prepare(TABLE)
        assertEquals(listOf(FELT, FELT), textures.added)
    }

    /** 選擇目前的主題時直接使用遊戲的圖片，不另外讀取資源包。 */
    @Test
    fun `the active theme uses the images of the game`() {
        models.choose(themeId = "wood", activeId = "wood")
        val state = models.prepare(TABLE)
        assertTrue(state.isVisible)
        assertEquals(setOf(STATE, MODEL, FELT, WOOD), state.files)
        assertNull(packs.stacked)
        assertEquals(emptyMap(), textures.held)
    }

    /**
     * 選擇竹子主題。
     *
     * @param files 主題提供的檔案，以及提供它的資源包與內容。
     */
    private fun choose(vararg files: Pair<ResourceLocation, Pair<String, String>>) {
        packs.resources = fakeResources(current + files)
        models.choose(themeId = "bamboo", activeId = "wood")
    }

    /** 不建立圖片，只記錄要求。 */
    private class FakeTextures : PreviewModelTextures {
        /** 尚未釋放、畫在模型上的圖片與提供它的資源包。 */
        val held = mutableMapOf<ResourceLocation, String>()

        /** 尚未釋放、直接畫出的圖片與提供它的資源包。 */
        val heldImages = mutableMapOf<ResourceLocation, String>()

        /** 依序加入過的圖片。 */
        val added = mutableListOf<ResourceLocation>()

        override fun add(modelImages: Map<ResourceLocation, Resource>, images: Map<ResourceLocation, Resource>) {
            modelImages.forEach { (file, resource) -> held[file] = resource.sourcePackId() }
            images.forEach { (file, resource) -> heldImages[file] = resource.sourcePackId() }
            added += modelImages.keys + images.keys
        }

        override fun draw(draw: () -> Unit) = draw()

        override fun release() {
            held.clear()
            heldImages.clear()
        }
    }

    private companion object {
        /** 桌子的方塊狀態。 */
        val STATE = resourceId("mahjongcraft", "blockstates/table.json")

        /** 桌子的模型。 */
        val MODEL = resourceId("mahjongcraft", "models/table.json")

        /** 桌面的圖片。 */
        val FELT = resourceId("mahjongcraft", "textures/felt.png")

        /** 桌腳的圖片。 */
        val WOOD = resourceId("mahjongcraft", "textures/wood.png")

        /** 桌子的預覽內容。 */
        val TABLE = ThemePreviewContent(definitions = setOf(STATE))
    }
}
