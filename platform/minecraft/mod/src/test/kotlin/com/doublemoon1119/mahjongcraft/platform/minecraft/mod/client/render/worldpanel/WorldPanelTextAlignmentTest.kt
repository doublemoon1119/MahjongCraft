package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證世界面板上圖示與文字以看得見的字高互相置中。 */
class WorldPanelTextAlignmentTest {
    /** 文字看得見的部分以指定中線置中，放大時一起放大。 */
    @Test
    fun `text is centred on a line by its visible height`() {
        assertEquals(expected = 2.5f, actual = WorldPanelRenderer.textTopCenteredOn(centerY = 6f))
        assertEquals(expected = -1f, actual = WorldPanelRenderer.textTopCenteredOn(centerY = 6f, scale = 2f))
    }

    /** 圖示的中線與同列文字看得見部分的中線一致。 */
    @Test
    fun `an icon is centred on the visible text of its row`() {
        val iconTop = WorldPanelRenderer.iconTopCenteredOnText(textTop = 0f, iconHeight = 10f)

        assertEquals(expected = -1.5f, actual = iconTop)
        assertEquals(expected = WorldPanelRenderer.textTopCenteredOn(iconTop + 5f), actual = 0f)
    }
}
