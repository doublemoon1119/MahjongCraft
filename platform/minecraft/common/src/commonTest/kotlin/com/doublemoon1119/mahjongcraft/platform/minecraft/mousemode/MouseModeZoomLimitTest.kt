package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import kotlin.test.Test
import kotlin.test.assertTrue

/** 驗證滑鼠模式最多能放大到多少。 */
class MouseModeZoomLimitTest {
    /** 常見的螢幕比例與張數可以放大到接近上限，手牌剛好不會沉到桌面下。 */
    @Test
    fun `a usual hand can be zoomed in almost to the end of the range`() {
        listOf(4.0 / 3, 16.0 / 9, 21.0 / 9).forEach { aspect ->
            val limit = limitOf(aspect = aspect, width = 1.7)

            assertTrue(limit in 1.25..TableCameraView.ZOOM_RANGE.endInclusive, "The limit at $aspect is $limit")
        }
    }

    /** 張數多的手牌離鏡頭較遠，能放大的比較少，但一定可以用預設的倍率。 */
    @Test
    fun `a wide hand limits the zoom more`() {
        val usual = limitOf(aspect = 16.0 / 9, width = 1.7)
        val wide = limitOf(aspect = 16.0 / 9, width = 2.1)

        assertTrue(wide < usual, "The limit of the wide hand is $wide and the usual one $usual")
        assertTrue(wide >= TableCameraView.DEFAULT_ZOOM)
    }

    /** 視窗很窄時也能使用預設的倍率。 */
    @Test
    fun `the default zoom is always allowed`() {
        assertTrue(limitOf(aspect = 0.8, width = 2.1) >= TableCameraView.DEFAULT_ZOOM)
    }

    /** 以預設的角度與傾斜計算上限。 */
    private fun limitOf(aspect: Double, width: Double): Double = MouseModeZoomLimit.of(
        aspect = aspect,
        pitchDegrees = TableCameraView.DEFAULT_PITCH,
        tiltDegrees = 45.0,
        handWidth = width,
        tileSize = MahjongTileSize.BASE,
    )
}
