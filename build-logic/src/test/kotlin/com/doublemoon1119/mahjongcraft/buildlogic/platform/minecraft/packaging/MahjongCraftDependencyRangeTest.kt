package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.packaging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 第三方 mod 依賴 MahjongCraft 的版本範圍寫法。 */
class MahjongCraftDependencyRangeTest {
    /** 主版本為 0 時，上限是下一個次版本；建置資訊不進入範圍。 */
    @Test
    fun `a 0 major version stops before the next minor series`() {
        assertEquals(">=0.4.0 <0.5.0-", MahjongCraftDependencyRange.fabric("0.4.0"))
        assertEquals("[0.4.0,0.5.0-alpha)", MahjongCraftDependencyRange.maven("0.4.0"))
        assertEquals(">=0.4.1-SNAPSHOT <0.5.0-", MahjongCraftDependencyRange.fabric("0.4.1-SNAPSHOT+1.21.1-fabric"))
        assertEquals("[0.4.1-SNAPSHOT,0.5.0-alpha)", MahjongCraftDependencyRange.maven("0.4.1-SNAPSHOT+1.21.1-fabric"))
    }

    /** 主版本 1 起，上限是下一個主版本。 */
    @Test
    fun `a later major version stops before the next major series`() {
        assertEquals(">=1.2.3 <2.0.0-", MahjongCraftDependencyRange.fabric("1.2.3"))
        assertEquals("[1.2.3,2.0.0-alpha)", MahjongCraftDependencyRange.maven("1.2.3"))
    }

    /** 不是語意化版本時拒絕產生範圍。 */
    @Test
    fun `a version that is not semantic is rejected`() {
        assertFailsWith<IllegalArgumentException> { MahjongCraftDependencyRange.fabric("unspecified") }
    }
}
