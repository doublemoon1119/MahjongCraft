package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.testPackResources
import net.minecraft.server.packs.resources.Resource
import net.minecraft.server.packs.resources.ResourceMetadata
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 驗證動畫圖片在預覽中顯示的一格。圖片寬 16、高 48，共三格。 */
class PreviewFrameTest {
    /** 沒有動畫設定時使用整張圖片。 */
    @Test
    fun `an image without animation is used whole`() {
        assertEquals(PreviewFrame(x = 0, y = 0, width = 16, height = 48), first("{}"))
    }

    /** 沒有指定順序時為最上面的一格。 */
    @Test
    fun `an animation starts at the top by default`() {
        assertEquals(PreviewFrame(x = 0, y = 0, width = 16, height = 16), first("""{"animation":{}}"""))
    }

    /** 指定順序時為順序中的第一格，不存在的格數略過。 */
    @Test
    fun `an animation starts at its first valid frame`() {
        assertEquals(PreviewFrame(x = 0, y = 16, width = 16, height = 16), first("""{"animation":{"frames":[1,1]}}"""))
        assertEquals(PreviewFrame(x = 0, y = 32, width = 16, height = 16), first("""{"animation":{"frames":[9,2,0]}}"""))
        assertEquals(PreviewFrame(x = 8, y = 0, width = 8, height = 16), first("""{"animation":{"width":8,"height":16,"frames":[1,0]}}"""))
    }

    /** 只剩一格有效時遊戲不播放動畫，固定顯示左上角。 */
    @Test
    fun `a single valid frame shows the top left`() {
        assertEquals(PreviewFrame(x = 0, y = 0, width = 16, height = 16), first("""{"animation":{"frames":[2,9]}}"""))
    }

    /** 每格的大小不能整除圖片時無法使用。 */
    @Test
    fun `a frame size that does not fit is refused`() {
        assertNull(first("""{"animation":{"width":7,"height":16}}"""))
        assertNull(first("""{"animation":{"width":32,"height":16}}"""))
    }

    /** 損壞的設定檔一律回報為讀取失敗，不讓其他例外傳出。 */
    @Test
    fun `broken settings are reported as a read failure`() {
        listOf("{", """{"animation":[]}""", """{"animation":{"width":0}}""", """{"animation":{"frames":["a"]}}""").forEach { content ->
            assertFailsWith<IOException>(content) { first(content) }
        }
    }

    /**
     * 以指定的設定檔找出要顯示的一格。
     *
     * @param metadata 設定檔的內容。
     * @return 要顯示的一格。
     */
    private fun first(metadata: String): PreviewFrame? {
        val resource = Resource(testPackResources("test", Path.of("")), { "".byteInputStream() }, { ResourceMetadata.fromJsonStream(metadata.byteInputStream()) })
        return PreviewFrame.first(resource, imageWidth = 16, imageHeight = 48)
    }
}
