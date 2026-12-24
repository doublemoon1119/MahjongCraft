package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 判斷主題有沒有更換預覽中的某一頁。 */
class ThemePreviewPageTest {
    /** 只更換 HUD 的主題，只有 HUD 那一頁算是更換。 */
    @Test
    fun `a page counts as changed only by its own images`() {
        val files = setOf(InterfaceBackground.HUD_ANALYSIS.texturePath)
        assertTrue(ThemePreviewPage.HUD.isChangedBy(files))
        assertFalse(ThemePreviewPage.MENUS.isChangedBy(files))
    }

    /** 沒有更換介面的主題，例如只更換麻將牌，兩頁都不算更換。 */
    @Test
    fun `other files do not change a page`() {
        val files = setOf("textures/block/mahjong_tile.png")
        assertFalse(ThemePreviewPage.entries.any { it.isChangedBy(files) })
    }
}
