package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證資訊面板直立，只在水平方向轉向鏡頭的位置。 */
class UprightPanelFacingTest {
    /** 鏡頭往下看時，面板仍然直立，正面朝向鏡頭的水平方向。 */
    @Test
    fun `the panel stays upright while the camera looks down`() {
        val lookingDown = Quaternionf().rotateY(0.3f).rotateX((PI / 4).toFloat())
        val rotation = UprightPanelFacing.rotation(lookingDown, Vector3f(0f, 2f, 3f))

        val up = rotation.transform(Vector3f(0f, 1f, 0f))
        val front = rotation.transform(Vector3f(0f, 0f, 1f))
        assertEquals(1f, up.y, TOLERANCE)
        assertEquals(0f, front.y, TOLERANCE)
        assertEquals(1f, abs(front.z), TOLERANCE)
    }

    /** 固定朝向的面板不隨視角轉動，由背後看時改畫另一面，兩面都直立。 */
    @Test
    fun `a fixed panel shows the side towards the viewer`() {
        val front = Vector3f(0f, 0f, 1f)

        /**
         * 從某個水平角度往下看時，面板的轉向。
         *
         * @param yaw 視角的水平角度。
         * @return 面板的轉向。
         */
        fun seenFrom(yaw: Float): Quaternionf = UprightPanelFacing.rotation(
            cameraFacing = Quaternionf().rotateX((PI / 4).toFloat()).rotateY(yaw).conjugate().rotateY(PI.toFloat()),
            toCamera = front,
        )

        val before = seenFrom(0.4f)
        val turned = seenFrom(1.2f)
        val behind = seenFrom(0.4f + PI.toFloat())
        assertEquals(1f, before.transform(Vector3f(0f, 1f, 0f)).y, TOLERANCE)
        assertEquals(1f, behind.transform(Vector3f(0f, 1f, 0f)).y, TOLERANCE)
        assertEquals(before.transform(Vector3f(front)).z, turned.transform(Vector3f(front)).z, TOLERANCE)
        assertEquals(1f, abs(before.transform(Vector3f(front)).z), TOLERANCE)
        assertEquals(-before.transform(Vector3f(front)).z, behind.transform(Vector3f(front)).z, TOLERANCE)
    }

    /** 鏡頭原地轉頭時，面板的朝向只看鏡頭的位置，不跟著轉。 */
    @Test
    fun `turning the head in place does not turn the panel`() {
        val toCamera = Vector3f(1f, 0.5f, 2f)
        val a = UprightPanelFacing.rotation(Quaternionf().rotateY(2.6f), toCamera)
        val b = UprightPanelFacing.rotation(Quaternionf().rotateY(2.9f).rotateX(0.4f), toCamera)

        val frontA = a.transform(Vector3f(0f, 0f, 1f))
        val frontB = b.transform(Vector3f(0f, 0f, 1f))
        assertEquals(frontA.x, frontB.x, TOLERANCE)
        assertEquals(frontA.z, frontB.z, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 1.0e-4f
    }
}
