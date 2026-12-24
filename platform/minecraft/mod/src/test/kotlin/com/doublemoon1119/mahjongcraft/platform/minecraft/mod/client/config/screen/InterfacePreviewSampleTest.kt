package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 判斷主題有沒有更換預覽中畫面與 HUD 的範例。 */
class InterfacePreviewSampleTest {
    /** 只更換 HUD 的主題，只有 HUD 那一頁算是更換。 */
    @Test
    fun `a page counts as changed only by its own images`() {
        val files = setOf(resourceId("mahjongcraft", InterfaceBackground.HUD_ANALYSIS.texturePath))
        assertTrue(InterfacePreviewSample.HUD.isChangedBy(files))
        assertFalse(InterfacePreviewSample.MENUS.isChangedBy(files))
    }

    /** 沒有更換介面的主題，例如只更換麻將牌，兩頁都不算更換。 */
    @Test
    fun `other files do not change a page`() {
        val files = setOf(resourceId("mahjongcraft", "textures/block/mahjong_tile.png"))
        assertFalse(InterfacePreviewSample.entries.any { it.isChangedBy(files) })
    }
}
