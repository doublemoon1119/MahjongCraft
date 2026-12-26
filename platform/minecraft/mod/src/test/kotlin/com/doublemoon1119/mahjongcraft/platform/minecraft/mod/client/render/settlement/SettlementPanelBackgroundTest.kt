package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證結算面板在牌桌上方與固定在畫面上時的底色。 */
class SettlementPanelBackgroundTest {
    /** 在牌桌上方時維持原本的底色。 */
    @Test
    fun `the panel above the table keeps its colour`() {
        listOf(0xB8000000.toInt(), 0x80402010.toInt()).forEach { assertEquals(it, SettlementPanelBackground.argbAt(it, screenShare = 0f)) }
    }

    /** 固定在畫面上時幾乎不透明，後面的牌不會透出來。 */
    @Test
    fun `the panel on the screen is nearly opaque`() {
        assertEquals(0xF2101722.toInt(), SettlementPanelBackground.argbAt(0xB8000000.toInt(), screenShare = 1f))
    }

    /** 模板自訂的顏色不變，原本更不透明時也不會變淡。 */
    @Test
    fun `a custom colour is kept on the screen`() {
        assertEquals(0xF2402010.toInt(), SettlementPanelBackground.argbAt(0x80402010.toInt(), screenShare = 1f))
        assertEquals(0xFF402010.toInt(), SettlementPanelBackground.argbAt(0xFF402010.toInt(), screenShare = 1f))
    }
}
