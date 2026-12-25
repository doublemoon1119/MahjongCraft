package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import kotlin.test.Test
import kotlin.test.assertEquals

class TableStatusPanelRendererTest {
    /** 原版文字著色器丟掉 `color.a < 0.1` 的像素，這些顏色都要改用不會丟掉像素的圖層，淡入淡出才不會突然出現或消失。 */
    @Test
    fun `every colour the text shader would discard uses the faint layer`() {
        (0..255).forEach { alpha ->
            assertEquals(alpha / 255f < 0.1f, TableStatusPanelRenderer.isFaint(alpha), "alpha $alpha")
        }
    }
}
