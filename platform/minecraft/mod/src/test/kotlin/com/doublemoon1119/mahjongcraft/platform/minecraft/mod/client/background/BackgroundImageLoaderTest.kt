package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundScaling
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceMetadata
import net.minecraft.server.packs.resources.ResourceProvider
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證從資源包讀取底圖與延展方式。 */
class BackgroundImageLoaderTest {
    /** 只載入資源包提供的底圖，並讀取同名設定檔的延展方式。 */
    @Test
    fun `loads only the provided images`() {
        val resources = resources(
            InterfaceBackground.CARD to null,
            InterfaceBackground.SETTLEMENT to """{"gui":{"scaling":{"type":"tile","width":16,"height":16}}}""",
        )

        assertEquals(
            expected = mapOf(
                InterfaceBackground.CARD to BackgroundImage(texture(InterfaceBackground.CARD), BackgroundScaling.Stretch),
                InterfaceBackground.SETTLEMENT to BackgroundImage(texture(InterfaceBackground.SETTLEMENT), BackgroundScaling.Tile(width = 16, height = 16)),
            ),
            actual = loader().load(resources),
        )
    }

    /** 設定檔有錯時只影響延展方式，底圖仍然使用。 */
    @Test
    fun `stretches an image whose metadata is broken`() {
        val broken = listOf("not json", """{"gui":{"scaling":{"type":"unknown"}}}""", """{"gui":5}""")

        broken.forEach { metadata ->
            val loaded = loader().load(resources(InterfaceBackground.TAB to metadata))
            assertEquals(BackgroundScaling.Stretch, loaded[InterfaceBackground.TAB]?.scaling, "Metadata: $metadata")
        }
    }

    /** 圖片讀不出來時視為沒有提供，不影響其他底圖。 */
    @Test
    fun `skips an unreadable image`() {
        val loader = loader { stream -> if (stream.read() == InterfaceBackground.TAB.ordinal) throw IOException("Broken image") }

        assertEquals(setOf(InterfaceBackground.CARD), loader.load(resources(InterfaceBackground.CARD to null, InterfaceBackground.TAB to null)).keys)
    }

    /** 讀取時可以決定另外使用的貼圖，延展方式仍然來自資源包中同名的設定檔。 */
    @Test
    fun `uses the texture chosen while reading`() {
        val texture = resourceId("mahjongcraft", "elsewhere")
        val resources = resources(InterfaceBackground.CARD to """{"gui":{"scaling":{"type":"tile","width":16,"height":16}}}""")

        assertEquals(
            expected = mapOf(InterfaceBackground.CARD to BackgroundImage(texture, BackgroundScaling.Tile(width = 16, height = 16))),
            actual = BackgroundImageLoader { _, _ -> texture }.load(resources),
        )
    }

    /**
     * 建立沿用資源包識別碼的讀取器。
     *
     * @param check 讀取圖片內容。
     * @return 讀取器。
     */
    private fun loader(check: (InputStream) -> Unit = {}): BackgroundImageLoader = BackgroundImageLoader { background, stream ->
        check(stream)
        texture(background)
    }

    /**
     * 建立提供指定底圖的資源來源。圖片內容是一個位元組，值為底圖的順序。
     *
     * @param provided 底圖與設定檔內容。沒有設定檔時為 null。
     * @return 資源來源。
     */
    private fun resources(vararg provided: Pair<InterfaceBackground, String?>): ResourceProvider {
        val byId = provided.associate { (background, metadata) ->
            texture(background) to Resource(
                testPackResources("test", Path.of("")),
                { byteArrayOf(background.ordinal.toByte()).inputStream() },
                { metadata?.let { ResourceMetadata.fromJsonStream(it.byteInputStream()) } ?: ResourceMetadata.EMPTY },
            )
        }
        return ResourceProvider { id -> Optional.ofNullable(byId[id]) }
    }

    /**
     * 底圖的資源識別碼。
     *
     * @param background 介面背景。
     * @return 資源識別碼。
     */
    private fun texture(background: InterfaceBackground): Identifier = resourceId("mahjongcraft", background.texturePath)
}
