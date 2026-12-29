package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證滑鼠模式與牌譜回放共用的遠近計算。 */
class MouseModeZoomTest {
    /** 個人設定的百分比換算成倍率。 */
    @Test
    fun `The configured percentage becomes a zoom factor`() {
        assertEquals(1.2, MouseModeZoom.of(MouseModeConfig(zoomPercent = 120)), TOLERANCE)
    }

    /** 往上捲放大、往下捲縮小，一上一下回到原本的倍率。 */
    @Test
    fun `Scrolling up and back down returns to the same zoom`() {
        val larger = assertNotNull(MouseModeZoom.scrolled(zoom = 1.0, amount = 1.0, maximum = 1.3))

        assertTrue(larger > 1.0)
        assertEquals(1.0, assertNotNull(MouseModeZoom.scrolled(zoom = larger, amount = -1.0, maximum = 1.3)), TOLERANCE)
    }

    /** 想要的倍率超過目前的上限時，放大維持原本想要的倍率，縮小從看得到的倍率開始。 */
    @Test
    fun `A zoom above the maximum is kept when enlarging and shrinks from what is shown`() {
        assertNull(MouseModeZoom.scrolled(zoom = 1.3, amount = 1.0, maximum = 1.1))
        assertTrue(assertNotNull(MouseModeZoom.scrolled(zoom = 1.3, amount = -1.0, maximum = 1.1)) < 1.1)
    }

    /** 一次捲很多格時停在範圍的兩端。 */
    @Test
    fun `Large scrolls stop at both ends of the range`() {
        assertEquals(1.1, MouseModeZoom.scrolled(zoom = 1.0, amount = 100.0, maximum = 1.1))
        assertEquals(TableCameraView.ZOOM_RANGE.start, MouseModeZoom.scrolled(zoom = 1.0, amount = -100.0, maximum = 1.1))
    }

    private companion object {
        /** 比較倍率時容許的浮點誤差。 */
        const val TOLERANCE: Double = 1e-9
    }
}
