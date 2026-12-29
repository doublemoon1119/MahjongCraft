package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import com.mojang.blaze3d.vertex.PoseStack
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 以實際矩陣保護邏輯驗證 GUI 與離屏投影，無須建立 OpenGL 視窗。 */
class CharacterPreviewProjectionTest {
    /** 共用保護在 GUI 內保留深度位移，不能把整個模型裁掉。 */
    @Test
    fun `shared scope retains GUI depth inside the clipping planes`() {
        val matrices = PoseStack()
        matrices.translate(0.0, 0.0, -11000.0)
        val projection = Matrix4f().setOrtho(0f, 320f, 180f, 0f, 1000f, 21000f)
        CharacterPreviewRenderState.ModelViewScope(push = { matrices.pushPose() }, pop = { matrices.popPose() }).use {
            val point = projection.mul(matrices.last().pose()).transformProject(Vector3f(160f, 90f, 50f))
            assertTrue(point.z in -1f..1f, "The production scope must retain GUI depth translation")
        }
    }

    /** 離屏圖片可自行重設原點，但結束後仍回到原本的 GUI 座標系。 */
    @Test
    fun `offscreen reset restores the caller model view`() {
        val matrices = PoseStack()
        matrices.translate(0.0, 0.0, -11000.0)
        val original = Matrix4f(matrices.last().pose())
        CharacterPreviewRenderState.ModelViewScope(push = { matrices.pushPose() }, pop = { matrices.popPose() }).use {
            matrices.setIdentity()
            val projection = Matrix4f().setOrtho(0f, 128f, 128f, 0f, -1000f, 1000f)
            val point = projection.mul(matrices.last().pose()).transformProject(Vector3f(64f, 64f, 50f))
            assertTrue(point.z in -1f..1f, "Portrait capture must use its own projection")
        }
        assertEquals(original, matrices.last().pose())
    }

    /** 提供者繪製失敗也不能把新的位移留給後面的介面。 */
    @Test
    fun `failing preview restores the caller model view`() {
        val matrices = PoseStack()
        matrices.translate(0.0, 0.0, -11000.0)
        val original = Matrix4f(matrices.last().pose())
        assertFailsWith<IllegalStateException> {
            CharacterPreviewRenderState.ModelViewScope(push = { matrices.pushPose() }, pop = { matrices.popPose() }).use {
                matrices.setIdentity()
                error("Simulated renderer failure")
            }
        }
        assertEquals(original, matrices.last().pose())
    }

    /** 頭像範圍的四個邊落在整張圖片的四個邊；沒有指定範圍時使用整張畫布。 */
    @Test
    fun `a portrait region fills the whole image`() {
        val head = NativeCharacterPreviewRenderer.portraitProjection(AiCharacterPreviewRegion(left = 0.25f, top = 0f, right = 0.75f, bottom = 0.5f))
        assertCorners(projection = head, left = 32f, top = 0f, right = 96f, bottom = 64f)

        assertCorners(projection = NativeCharacterPreviewRenderer.portraitProjection(null), left = 0f, top = 0f, right = 128f, bottom = 128f)
    }

    /** 畫布上的這個範圍剛好填滿投影後的圖片，上緣在上。 */
    private fun assertCorners(projection: Matrix4f, left: Float, top: Float, right: Float, bottom: Float) {
        val topLeft = projection.transformProject(Vector3f(left, top, 50f))
        val bottomRight = projection.transformProject(Vector3f(right, bottom, 50f))
        assertEquals(listOf(-1f, 1f), listOf(topLeft.x, topLeft.y))
        assertEquals(listOf(1f, -1f), listOf(bottomRight.x, bottomRight.y))
    }
}
