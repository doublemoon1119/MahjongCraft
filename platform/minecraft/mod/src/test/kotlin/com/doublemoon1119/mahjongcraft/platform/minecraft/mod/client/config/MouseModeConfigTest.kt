package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證滑鼠模式設定的範圍。 */
class MouseModeConfigTest {
    /** 設定接受的範圍與鏡頭接受的範圍相同，預設值也相同。 */
    @Test
    fun `the ranges and defaults match the camera`() {
        val defaults = MouseModeConfig()

        assertEquals(TableCameraView.ZOOM_RANGE, MouseModeConfig.ZOOM_PERCENT_RANGE.first / 100.0..MouseModeConfig.ZOOM_PERCENT_RANGE.last / 100.0)
        assertEquals(TableCameraView.PITCH_RANGE, MouseModeConfig.PITCH_DEGREES_RANGE.first.toDouble()..MouseModeConfig.PITCH_DEGREES_RANGE.last.toDouble())
        assertEquals(TableCameraView.SIDE_RANGE, MouseModeConfig.SIDE_DEGREES_RANGE.first.toDouble()..MouseModeConfig.SIDE_DEGREES_RANGE.last.toDouble())
        assertEquals(TableCameraView.DEFAULT_ZOOM, defaults.zoomPercent / 100.0)
        assertEquals(TableCameraView.DEFAULT_PITCH, defaults.pitchDegrees.toDouble())
    }

    /** 超出範圍的設定不接受。 */
    @Test
    fun `values outside the ranges are refused`() {
        assertFailsWith<IllegalArgumentException> { MouseModeConfig(zoomPercent = 200) }
        assertFailsWith<IllegalArgumentException> { MouseModeConfig(pitchDegrees = 90) }
        assertFailsWith<IllegalArgumentException> { MouseModeConfig(sideDegrees = -21) }
    }
}
