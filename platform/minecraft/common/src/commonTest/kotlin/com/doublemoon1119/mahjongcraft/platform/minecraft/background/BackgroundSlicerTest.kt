package com.doublemoon1119.mahjongcraft.platform.minecraft.background

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證底圖切割後拼滿面板。 */
class BackgroundSlicerTest {
    /** 整張拉伸只有一塊。 */
    @Test
    fun `stretches the whole image over the panel`() {
        assertEquals(
            expected = listOf(BackgroundPiece(x = BackgroundSpan(0f, 40f, 0f, 1f), y = BackgroundSpan(0f, 10f, 0f, 1f))),
            actual = BackgroundSlicer.slice(BackgroundScaling.Stretch, width = 40f, height = 10f),
        )
    }

    /** 重複鋪排時，最後一張放不下就裁掉，不壓縮。 */
    @Test
    fun `crops the last repeated tile`() {
        val pieces = BackgroundSlicer.slice(BackgroundScaling.Tile(width = 16, height = 16), width = 40f, height = 16f)

        assertEquals(
            expected = listOf(BackgroundSpan(0f, 16f, 0f, 1f), BackgroundSpan(16f, 32f, 0f, 1f), BackgroundSpan(32f, 40f, 0f, 0.5f)),
            actual = pieces.map { it.x },
        )
    }

    /** 四個角維持大小，邊與中央重複。 */
    @Test
    fun `keeps the corners and repeats the centre`() {
        val scaling = BackgroundScaling.NineSlice(width = 16, height = 16, left = 4, top = 4, right = 4, bottom = 4)
        val pieces = BackgroundSlicer.slice(scaling, width = 24f, height = 16f)

        assertEquals(
            expected = listOf(
                BackgroundSpan(0f, 4f, 0f, 0.25f),
                BackgroundSpan(4f, 12f, 0.25f, 0.75f),
                BackgroundSpan(12f, 20f, 0.25f, 0.75f),
                BackgroundSpan(20f, 24f, 0.75f, 1f),
            ),
            actual = pieces.map { it.x }.distinct(),
        )
        assertEquals(12, pieces.size)
    }

    /** 面板放不下兩側邊框時，每側只畫靠外的一半，沒有中央。 */
    @Test
    fun `shrinks the borders of a small panel`() {
        val scaling = BackgroundScaling.NineSlice(width = 32, height = 32, left = 8, top = 8, right = 8, bottom = 8)
        val pieces = BackgroundSlicer.slice(scaling, width = 8f, height = 32f)

        assertEquals(
            expected = listOf(BackgroundSpan(0f, 4f, 0f, 0.125f), BackgroundSpan(4f, 8f, 0.875f, 1f)),
            actual = pieces.map { it.x }.distinct(),
        )
    }

    /** 沒有邊框的那一側不產生空的塊。 */
    @Test
    fun `omits sides without a border`() {
        val scaling = BackgroundScaling.NineSlice(width = 16, height = 16, left = 0, top = 4, right = 0, bottom = 0)

        assertEquals(2, BackgroundSlicer.slice(scaling, width = 16f, height = 16f).size)
    }

    /** 很小的底圖鋪滿大面板時改為拉伸，頂點數量有上限。 */
    @Test
    fun `limits the number of repeats`() {
        assertEquals(
            expected = listOf(BackgroundPiece(x = BackgroundSpan(0f, 400f, 0f, 1f), y = BackgroundSpan(0f, 100f, 0f, 1f))),
            actual = BackgroundSlicer.slice(BackgroundScaling.Tile(width = 1, height = 1), width = 400f, height = 100f),
        )
    }

    /** 小花紋在又寬又矮的面板上仍然重複，不會因為單一方向次數多就拉伸。 */
    @Test
    fun `repeats a small tile over a wide panel`() {
        assertEquals(200, BackgroundSlicer.slice(BackgroundScaling.Tile(width = 4, height = 4), width = 400f, height = 8f).size)
    }

    /** 各種大小下，各塊首尾相接、剛好蓋滿面板。 */
    @Test
    fun `covers every panel size without gaps`() {
        val scaling = BackgroundScaling.NineSlice(width = 20, height = 20, left = 3, top = 5, right = 7, bottom = 2)
        listOf(1f, 5f, 9.5f, 10f, 20f, 33.3f, 257f).forEach { size ->
            val spans = BackgroundSlicer.slice(scaling, width = size, height = 10f).map { it.x }.distinct()

            assertEquals(0f, spans.first().start, "Starts at the edge for $size")
            assertEquals(size, spans.last().end, "Ends at the edge for $size")
            spans.zipWithNext().forEach { (before, after) -> assertEquals(before.end, after.start, "Gap for $size") }
            assertTrue(spans.all { it.end > it.start && it.textureEnd > it.textureStart }, "Empty piece for $size")
        }
    }

    /** 沒有面積的面板不畫任何東西。 */
    @Test
    fun `draws nothing for an empty panel`() {
        assertEquals(emptyList(), BackgroundSlicer.slice(BackgroundScaling.Stretch, width = 0f, height = 10f))
    }
}
