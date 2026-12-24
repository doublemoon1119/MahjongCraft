package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證複本要放大多少才能保留新圖片的細節。 */
class PreviewAtlasScaleTest {
    /** 一樣大或比較小的圖片不需要放大。 */
    @Test
    fun `images of the same size or smaller need no scaling`() {
        assertEquals(0, PreviewAtlasScale.doublings(originalWidth = 32, originalHeight = 32, width = 32, height = 32))
        assertEquals(0, PreviewAtlasScale.doublings(originalWidth = 32, originalHeight = 32, width = 16, height = 16))
    }

    /** 以需要較多放大的一邊為準，介於兩個倍數之間時取較大的。 */
    @Test
    fun `the larger side decides`() {
        assertEquals(2, PreviewAtlasScale.doublings(originalWidth = 48, originalHeight = 64, width = 192, height = 256))
        assertEquals(2, PreviewAtlasScale.doublings(originalWidth = 32, originalHeight = 32, width = 32, height = 96))
    }

    /** 不超過自訂上限與顯示卡的上限。原本就超過時不放大。 */
    @Test
    fun `the copy stays within the limits`() {
        assertEquals(2, PreviewAtlasScale.limit(width = 1024, height = 512, supportedSide = 16384))
        assertEquals(1, PreviewAtlasScale.limit(width = 1024, height = 512, supportedSide = 2048))
        assertEquals(0, PreviewAtlasScale.limit(width = 8192, height = 8192, supportedSide = 16384))
    }
}
