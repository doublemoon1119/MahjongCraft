package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證畫面上的位置對應到手牌的第幾格。 */
class HandRowLineTest {
    /** 四個方向的座位都能從畫面上的位置找回同一格。 */
    @Test
    fun `the screen position maps back to the slot`() {
        listOf(0.0, 90.0, 180.0, 270.0).forEach { yaw ->
            val angle = yaw * PI / 180
            val shot = TableCameraFraming.of(TableCameraView(aspect = ASPECT)).shot(centerX = 5.0, tabletopY = 1.0, centerZ = -3.0, seatYaw = yaw)
            val line = HandRowLine(
                start = DiceAnimationVector(5.0 + sin(angle) - cos(angle), 1.2, -3.0 - cos(angle) - sin(angle)),
                step = DiceAnimationVector(cos(angle) * STEP, 0.0, sin(angle) * STEP),
            )
            val (right, _) = assertNotNull(shot.screenPosition(line.start.x + line.step.x * 3.5, line.start.y, line.start.z + line.step.z * 3.5, ASPECT))

            assertEquals(3.5, assertNotNull(line.columnAt(shot, right, ASPECT)), 1e-9)
        }
    }

    private companion object {
        /** 畫面比例。 */
        const val ASPECT: Double = 16.0 / 9

        /** 一格的寬度。 */
        const val STEP: Double = 0.15
    }
}
