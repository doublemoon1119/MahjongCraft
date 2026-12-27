package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [SettlementPage] 的測試。 */
class SettlementPageTest {
    /** 面板實體的類別要先初始化 Minecraft 才能載入。 */
    @BeforeTest
    fun setUp() = MinecraftTestBootstrap.ensure()

    /** 剛出現的半秒與開始淡出之後的點擊都不算。 */
    @Test
    fun `clicks count after the first half second until the page fades out`() {
        val page = SettlementPage(index = 0, startTick = 40L, fadeOutTick = 100L)

        assertFalse(page.acceptsClick(40.0))
        assertFalse(page.acceptsClick(49.9))
        assertTrue(page.acceptsClick(50.0))
        assertTrue(page.acceptsClick(99.9))
        assertFalse(page.acceptsClick(100.0))
    }

    /** 正在淡出的頁仍是顯示的頁，直到下一頁開始。 */
    @Test
    fun `a page is shown until the next one starts`() {
        val pages = ExhaustiveDrawSettlementPresentationEntity.pages(hasInformationPhase = true, durationTicks = 240L)

        assertNull(SettlementPage.shownAt(pages, 29.0))
        assertEquals(0, SettlementPage.shownAt(pages, 30.0)?.index)
        assertEquals(0, SettlementPage.shownAt(pages, 95.0)?.index)
        assertEquals(1, SettlementPage.shownAt(pages, 100.0)?.index)
        assertEquals(220L, pages.last().fadeOutTick)
    }

    /** 沒有人聽牌的流局只有排行一頁。 */
    @Test
    fun `an exhaustive draw without waits has only the ranking page`() {
        val pages = ExhaustiveDrawSettlementPresentationEntity.pages(hasInformationPhase = false, durationTicks = 180L)

        assertEquals(listOf(SettlementPage(index = 0, startTick = 40L, fadeOutTick = 160L)), pages)
    }
}
