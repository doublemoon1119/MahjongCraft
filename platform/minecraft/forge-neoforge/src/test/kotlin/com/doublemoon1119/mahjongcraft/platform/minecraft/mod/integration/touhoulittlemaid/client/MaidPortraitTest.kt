package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 依車萬女僕模型的一般頭身比例，頭像範圍在不同身高下都框住頭部。不經過實際繪製。 */
class MaidPortraitTest {
    /** 一般體型的頭在範圍內，量不出高度時相同；戴高帽的模型不會讓範圍改變。 */
    @Test
    fun `a normal model shows its head`() {
        val normal = region(modelHeight = 1.625f)
        assertHeadInside(normal, modelScale = 1f)

        assertEquals(edges(normal), edges(region(modelHeight = null)))
        assertEquals(edges(normal), edges(region(modelHeight = 2.2f)))
    }

    /** 模型較矮時仍框住頭部，而且範圍比一般體型小。 */
    @Test
    fun `a short model shows its head`() {
        val normal = region(modelHeight = 1.625f)
        val small = region(modelHeight = 1.625f * 0.6f)

        assertHeadInside(small, modelScale = 0.6f)
        assertTrue(small.top > normal.top)
        assertTrue(small.bottom - small.top < normal.bottom - normal.top)
    }

    /** 極端的高度也得到圖片內的正方形範圍。 */
    @Test
    fun `extreme heights stay inside the image`() {
        listOf(-1f, 0f, 0.1f, 100f).forEach { height ->
            val region = region(modelHeight = height)
            assertEquals(region.right - region.left, region.bottom - region.top, absoluteTolerance = 0.0001f)
        }
    }

    /** 一般體型的頭從 1.125 格到 1.625 格，依模型大小縮放後要在範圍內。 */
    private fun assertHeadInside(region: AiCharacterPreviewRegion, modelScale: Float) {
        val block = 0.8f / HEIGHT * modelScale
        assertTrue(region.top <= 0.9f - 1.625f * block, "The top of the head is cut off")
        assertTrue(region.bottom >= 0.9f - 1.125f * block, "The chin is cut off")
        assertTrue(region.left <= 0.5f - 0.25f * block && region.right >= 0.5f + 0.25f * block, "The sides of the head are cut off")
    }

    /** 以女僕的碰撞箱與眼睛高度取得範圍。 */
    private fun region(modelHeight: Float?): AiCharacterPreviewRegion = MaidPortrait.region(canvasSize = HEIGHT, eyeHeight = HEIGHT * 0.85f, modelHeight = modelHeight)

    /** 範圍的四個邊。 */
    private fun edges(region: AiCharacterPreviewRegion): List<Float> = listOf(region.left, region.top, region.right, region.bottom)

    private companion object {
        /** 女僕碰撞箱的高度。 */
        const val HEIGHT: Float = 1.5f
    }
}
