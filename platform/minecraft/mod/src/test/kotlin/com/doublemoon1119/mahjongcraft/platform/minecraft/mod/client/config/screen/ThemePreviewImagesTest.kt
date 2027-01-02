package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.FakeResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceProvider
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 驗證未套用主題的底圖從讀取、使用到釋放。 */
class ThemePreviewImagesTest {
    /** 玩家自己選取了一個資源包，目前使用木紋主題。 */
    private val packs = FakeResourcePackSelection(listOf("vanilla", "wood", "player"))

    /** 記錄登記與釋放的貼圖。 */
    private val textures = FakeTextures()

    /** 受測的預覽底圖。 */
    private val images = ThemePreviewImages(ThemeSwitcher(packs), textures)

    /** 資源包的疊放順序與實際套用後相同，玩家的資源包留在主題上面，選取的資源包不變。 */
    @Test
    fun `reads the packs in the order they would have after applying`() {
        images.show(themeId = "bamboo", activeId = "wood")
        assertEquals(listOf("vanilla", "bamboo", "player"), packs.stacked)

        images.show(themeId = null, activeId = "wood")
        assertEquals(listOf("vanilla", "player"), packs.stacked)
        assertEquals(listOf("vanilla", "wood", "player"), packs.ids)
    }

    /** 預覽期間使用所選主題的底圖，沒有提供的使用預設外觀。結束後其他畫面不受影響。 */
    @Test
    fun `only the preview uses the chosen images`() {
        provide(InterfaceBackground.CARD)
        images.show(themeId = "bamboo", activeId = "wood")

        images.draw {
            assertEquals(textures.id(InterfaceBackground.CARD), InterfaceBackgroundImages.select(InterfaceBackground.CARD)?.image?.texture)
            assertNull(InterfaceBackgroundImages.select(InterfaceBackground.TAB))
        }
        assertNull(InterfaceBackgroundImages.select(InterfaceBackground.CARD))
    }

    /** 損壞的圖片使用預設外觀，不影響其他圖片。 */
    @Test
    fun `a broken image falls back to the default look`() {
        provide(InterfaceBackground.CARD, InterfaceBackground.TAB)
        textures.broken = InterfaceBackground.TAB
        images.show(themeId = "bamboo", activeId = "wood")

        images.draw { assertNull(InterfaceBackgroundImages.select(InterfaceBackground.TAB)) }
        assertEquals(setOf(textures.id(InterfaceBackground.CARD)), textures.held)
    }

    /** 讀到一半失敗時，已經登記的貼圖也會釋放。 */
    @Test
    fun `releases the textures when reading fails part way`() {
        provide(InterfaceBackground.entries.first())
        val readable = packs.resources
        val last = resourceId("mahjongcraft", InterfaceBackground.entries.last().texturePath)
        packs.resources = ResourceProvider { id -> if (id == last) error("Unreadable pack") else readable.getResource(id) }

        assertFailsWith<IllegalStateException> { images.show(themeId = "bamboo", activeId = "wood") }
        assertEquals(emptySet(), textures.held)
    }

    /** 換主題、選回目前的主題與離開畫面時，都釋放之前的貼圖。 */
    @Test
    fun `releases the textures when the choice changes or the screen closes`() {
        provide(InterfaceBackground.CARD)
        images.show(themeId = "bamboo", activeId = "wood")
        provide(InterfaceBackground.TAB)
        images.show(themeId = null, activeId = "wood")
        assertEquals(setOf(textures.id(InterfaceBackground.TAB)), textures.held)

        images.show(themeId = "wood", activeId = "wood")
        assertEquals(emptySet(), textures.held)

        images.show(themeId = "bamboo", activeId = "wood")
        images.release()
        assertEquals(emptySet(), textures.held)
        images.draw { assertNull(InterfaceBackgroundImages.select(InterfaceBackground.TAB)) }
    }

    /** 選擇目前的主題時直接使用目前的底圖，不讀取資源包。 */
    @Test
    fun `the active theme is not read again`() {
        images.show(themeId = "wood", activeId = "wood")
        assertNull(packs.stacked)
    }

    /**
     * 讓資源包提供指定的底圖。
     *
     * @param backgrounds 提供的底圖。
     */
    private fun provide(vararg backgrounds: InterfaceBackground) {
        val ids = backgrounds.map { resourceId("mahjongcraft", it.texturePath) }
        packs.resources = ResourceProvider { id ->
            Optional.ofNullable(id.takeIf(ids::contains)?.let { Resource(testPackResources("test", Path.of(""))) { byteArrayOf().inputStream() } })
        }
    }

    /** 不建立貼圖，只記錄尚未釋放的識別碼。 */
    private class FakeTextures : PreviewTextures {
        /** 已登記、尚未釋放的貼圖。 */
        val held = mutableSetOf<Identifier>()

        /** 讀取時視為損壞的底圖。沒有時為 null。 */
        var broken: InterfaceBackground? = null

        override fun register(background: InterfaceBackground, stream: InputStream): Identifier {
            if (background == broken) throw IOException("Broken image")
            return id(background).also(held::add)
        }

        override fun release(texture: Identifier) {
            held -= texture
        }

        /**
         * 測試使用的貼圖識別碼。
         *
         * @param background 介面背景。
         * @return 識別碼。
         */
        fun id(background: InterfaceBackground): Identifier = resourceId("mahjongcraft", "preview/${background.fileName}")
    }
}
