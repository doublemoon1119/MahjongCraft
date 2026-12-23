package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

/** 驗證結算版面最外層容器的判斷。 */
class PresentationPanelContainerTest {
    /** 略過包裝節點，找到第一個容器，內層的容器不算。 */
    @Test
    fun `finds the first container behind wrappers`() {
        val inner = PresentationLayout.Column(children = emptyList())
        val outer = PresentationLayout.Column(children = listOf(inner))

        assertSame(outer, outermostContainer(outer))
        assertSame(outer, outermostContainer(PresentationLayout.SizeConstraint(PresentationLayout.Weighted(outer))))
    }

    /** 沒有容器的版面沒有可以換成底圖的背景。 */
    @Test
    fun `finds nothing without a container`() {
        assertNull(outermostContainer(PresentationLayout.SizeConstraint(PresentationLayout.Spacer())))
    }
}
