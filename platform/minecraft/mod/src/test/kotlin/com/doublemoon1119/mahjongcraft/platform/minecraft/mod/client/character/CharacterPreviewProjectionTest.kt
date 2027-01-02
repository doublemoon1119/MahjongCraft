package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals

/** 以實際矩陣驗證頭像圖片的投影，無須建立 OpenGL 視窗。 */
class CharacterPreviewProjectionTest {
    /** 頭像範圍的四個邊落在整張圖片的四個邊；沒有指定範圍時使用整張畫布。 */
    @Test
    fun `a portrait region fills the whole image`() {
        val head = CharacterPreviewPortrait.projection(AiCharacterPreviewRegion(left = 0.25f, top = 0f, right = 0.75f, bottom = 0.5f))
        assertCorners(projection = head, left = 32f, top = 0f, right = 96f, bottom = 64f)

        assertCorners(projection = CharacterPreviewPortrait.projection(null), left = 0f, top = 0f, right = 128f, bottom = 128f)
    }

    /** 畫布上的這個範圍剛好填滿投影後的圖片，上緣在上。 */
    private fun assertCorners(projection: Matrix4f, left: Float, top: Float, right: Float, bottom: Float) {
        val topLeft = projection.transformProject(Vector3f(left, top, 50f))
        val bottomRight = projection.transformProject(Vector3f(right, bottom, 50f))
        assertEquals(listOf(-1f, 1f), listOf(topLeft.x, topLeft.y))
        assertEquals(listOf(1f, -1f), listOf(bottomRight.x, bottomRight.y))
    }
}
