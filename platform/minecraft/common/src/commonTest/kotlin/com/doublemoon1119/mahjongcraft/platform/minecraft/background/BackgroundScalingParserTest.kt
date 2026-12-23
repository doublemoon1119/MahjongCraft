package com.doublemoon1119.mahjongcraft.platform.minecraft.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證底圖設定檔的延展方式。 */
class BackgroundScalingParserTest {
    /** 沒有寫延展方式時整張拉伸。 */
    @Test
    fun `stretches when no scaling is given`() {
        assertEquals(BackgroundScaling.Stretch, BackgroundScalingParser.parse("{}"))
        assertEquals(BackgroundScaling.Stretch, BackgroundScalingParser.parse("""{"scaling":{"type":"stretch"}}"""))
    }

    /** 重複鋪排的尺寸照設定檔讀取。 */
    @Test
    fun `reads a tiled image`() {
        assertEquals(
            expected = BackgroundScaling.Tile(width = 16, height = 8),
            actual = BackgroundScalingParser.parse("""{"scaling":{"type":"tile","width":16,"height":8}}"""),
        )
    }

    /** 邊框寫成一個數字時，四側相同。 */
    @Test
    fun `reads one border width for every side`() {
        assertEquals(
            expected = BackgroundScaling.NineSlice(width = 32, height = 24, left = 4, top = 4, right = 4, bottom = 4),
            actual = BackgroundScalingParser.parse("""{"scaling":{"type":"nine_slice","width":32,"height":24,"border":4}}"""),
        )
    }

    /** 四側的邊框可以分開指定，不認得的欄位略過。 */
    @Test
    fun `reads separate borders and ignores unknown fields`() {
        val gui = """{"future":1,"scaling":{"type":"nine_slice","width":32,"height":24,"stretch_inner":true,"border":{"left":1,"top":2,"right":3,"bottom":0}}}"""

        assertEquals(
            expected = BackgroundScaling.NineSlice(width = 32, height = 24, left = 1, top = 2, right = 3, bottom = 0),
            actual = BackgroundScalingParser.parse(gui),
        )
    }

    /** 不合理的內容要回報，不能默默畫出奇怪的結果。 */
    @Test
    fun `rejects content that cannot be drawn`() {
        val invalid = listOf(
            "not json",
            "[]",
            """{"scaling":"tile"}""",
            """{"scaling":{}}""",
            """{"scaling":{"type":"unknown"}}""",
            """{"scaling":{"type":["tile"]}}""",
            """{"scaling":{"type":"tile","width":16}}""",
            """{"scaling":{"type":"tile","width":0,"height":16}}""",
            """{"scaling":{"type":"nine_slice","width":16,"height":16}}""",
            """{"scaling":{"type":"nine_slice","width":16,"height":16,"border":-1}}""",
            """{"scaling":{"type":"nine_slice","width":16,"height":16,"border":8}}""",
            """{"scaling":{"type":"nine_slice","width":16,"height":16,"border":{"left":2147483647,"top":0,"right":1,"bottom":0}}}""",
            """{"scaling":{"type":"nine_slice","width":16,"height":16,"border":{"left":2,"top":2,"right":2}}}""",
        )

        invalid.forEach { gui -> assertFailsWith<IllegalArgumentException>("Accepted $gui") { BackgroundScalingParser.parse(gui) } }
    }
}
