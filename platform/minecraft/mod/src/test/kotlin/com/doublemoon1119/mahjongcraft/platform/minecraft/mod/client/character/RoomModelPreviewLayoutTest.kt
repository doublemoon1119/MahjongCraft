package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.scaleLikeEntityPreview
import com.mojang.blaze3d.vertex.PoseStack
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 對照原有玩家呼叫的固定參數，避免模型顯示統一時改掉原版面。 */
class RoomModelPreviewLayoutTest {
    /** 卡片中心、腳底基線及游標參考點都與原有玩家呼叫相同。 */
    @Test
    fun `player placement matches the original room preview`() {
        assertEquals(
            expected = RoomModelPreviewLayout(155, 124, 36, 35f, 12f),
            actual = RoomModelPreviewLayout.forCard(area(left = 100, top = 40, width = 110), 120, 70),
        )
    }

    /** 不同視窗寬度仍使用原有玩家縮放上限與下限。 */
    @Test
    fun `player scale preserves the original limits`() {
        assertEquals(24, RoomModelPreviewLayout.forCard(area(left = 0, top = 0, width = 60), 0, 0).scale)
        assertEquals(30, RoomModelPreviewLayout.forCard(area(left = 0, top = 0, width = 90), 0, 0).scale)
        assertEquals(36, RoomModelPreviewLayout.forCard(area(left = 0, top = 0, width = 180), 0, 0).scale)
    }

    /** 非生物也使用原版預覽的 Z 軸翻轉，不能把模型背面當成正面。 */
    @Test
    fun `generic entity preview preserves vanilla coordinate handedness`() {
        val view = RoomModelPreviewLayout.forCard(area(left = 0, top = 0, width = 108), 54, 42)
        val matrices = PoseStack()
        scaleLikeEntityPreview(matrices, view.scale.toFloat())
        matrices.mulPose(view.modelRotation())
        val transform = matrices.last().pose()
        val right = transform.transformDirection(Vector3f(1f, 0f, 0f))
        val up = transform.transformDirection(Vector3f(0f, 1f, 0f))
        val front = transform.transformDirection(Vector3f(0f, 0f, 1f))
        assertTrue(right.x < 0f, "Preview must match vanilla horizontal orientation")
        assertTrue(up.y < 0f, "Model up must point toward the top of the screen")
        assertTrue(front.z < 0f, "Preview must preserve vanilla front-to-back orientation")
        assertEquals(180f, view.bodyYaw())
    }

    /**
     * 游標在卡片上方或下方時，身體都不傾斜，只有頭抬起或低下；左右偏移時身體與頭一起轉向游標。
     */
    @Test
    fun `the body stays upright and only the head follows the cursor vertically`() {
        val card = area(left = 0, top = 0, width = 108)
        val above = RoomModelPreviewLayout.forCard(card, mouseX = 54, mouseY = -200)
        val below = RoomModelPreviewLayout.forCard(card, mouseX = 54, mouseY = 400)
        val upright = Quaternionf().rotateZ(Math.PI.toFloat())
        for (view in listOf(above, below)) {
            assertTrue(view.modelRotation().equals(upright, 1.0e-6f), "The model must not tilt: ${view.modelRotation()}")
        }
        assertTrue(above.headPitch() < 0f, "A cursor above must raise the head")
        assertTrue(below.headPitch() > 0f, "A cursor below must lower the head")
        assertEquals(180f, above.bodyYaw())
        assertEquals(180f, above.headYaw())
        val right = RoomModelPreviewLayout.forCard(card, mouseX = 300, mouseY = 42)
        assertTrue(right.bodyYaw() < 180f && right.headYaw() < right.bodyYaw(), "The head turns further than the body: $right")
    }

    /** 套用預覽縮放後法線仍是單位長度，寫入頂點時不重新正規化的載入器也不會讓模型變暗。 */
    @Test
    fun `preview scale keeps normals at unit length`() {
        val view = RoomModelPreviewLayout.forCard(area(left = 0, top = 0, width = 108), 54, 42)
        val matrices = PoseStack()
        scaleLikeEntityPreview(matrices, view.scale.toFloat())
        for (direction in listOf(Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f))) {
            val normal = direction.mul(matrices.last().normal())
            assertEquals(1f, normal.length(), 0.01f, "Normal $normal must keep unit length")
        }
    }

    /**
     * 建立未放大的卡片人物範圍，腳底在卡片頂端下方 84。
     *
     * @param left 卡片左界。
     * @param top 卡片頂端。
     * @param width 卡片寬度。
     * @return 放大倍數為 1 的人物範圍。
     */
    private fun area(left: Int, top: Int, width: Int) = RoomFigureArea(left = left, top = top, width = width, feetY = top + 84, scale = 1f)
}
