package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證對局數據畫面在各種視窗大小下，各區塊都在內容寬度內且互不重疊。 */
class PlayerStatisticsLayoutTest {
    /** 工具列與各張卡片的內容都在內容寬度內，同組互不重疊。 */
    @Test
    fun `every part stays inside the content and apart from its neighbours`() {
        listOf(320, 427, 480, 960).forEach { width ->
            listOf(3, 4).forEach { ranks ->
                val layout = layout(width = width, ranks = ranks)
                val labels = listOf(
                    Bounds(layout.ruleLabelX, layout.rule.y, LABEL_WIDTH, layout.rule.height),
                    Bounds(layout.periodLabelX, layout.period.y, LABEL_WIDTH, layout.period.height),
                    Bounds(layout.humansLabelX, layout.humans.y, LABEL_WIDTH, layout.humans.height),
                )
                val groups = listOf(
                    labels + listOf(layout.rule, layout.period, layout.humans, layout.refresh),
                    listOf(layout.visibility, layout.browse, Bounds(layout.visibilityLabelX, layout.visibility.y, LABEL_WIDTH, layout.visibility.height)),
                    listOf(layout.player, layout.headline, layout.ranks, layout.recent, layout.details),
                    List(PlayerStatisticsLayout.HEADLINE_COUNT, layout::headline),
                    (1..ranks).map(layout::rankRow),
                    List(DETAIL_COUNT, layout::detail),
                )
                groups.forEach { group ->
                    group.forEach { assertTrue(it.x >= layout.frame.contentLeft && it.right <= layout.frame.contentRight, "$width: $it") }
                    group.forEachIndexed { index, first -> group.drop(index + 1).forEach { assertTrue(first.isApartFrom(it), "$width: $first $it") } }
                }
                assertTrue(layout.visibility.y >= layout.player.y && layout.visibility.bottom <= layout.player.bottom)
                assertTrue(layout.rankRow(ranks).bottom <= layout.ranks.bottom)
                assertTrue(layout.detail(DETAIL_COUNT - 1).bottom <= layout.details.bottom)
                assertEquals(layout.details.bottom, layout.cardsHeight)
            }
        }
    }

    /** 最近一場在圖的右界，最多場數時最早的一場在左界；第一名在最後一名上方，都在卡片內。 */
    @Test
    fun `the recent ranks fill their chart`() {
        val layout = layout(width = 960)

        assertEquals(layout.chart.right, layout.chartX(0))
        assertEquals(layout.chart.x, layout.chartX(PlayerStatisticsLayout.RECENT_COUNT - 1))
        assertTrue(layout.chartY(1) < layout.chartY(4))
        assertTrue(layout.chartY(1) >= layout.recent.y + PlayerStatisticsLayout.HEADING_HEIGHT)
        assertTrue(layout.chartY(4) + PlayerStatisticsLayout.CHART_POINT_RADIUS < layout.recent.bottom - PlayerStatisticsLayout.CHART_CAPTION_HEIGHT)
    }

    /** 內容較窄時工具列排成兩列，名次比例與最近名次上下排列。 */
    @Test
    fun `parts wrap in a narrow window`() {
        val wide = layout(width = 960)
        val narrow = layout(width = 320)

        assertTrue(wide.singleRowToolbar && wide.ranksBesideRecent)
        assertEquals(wide.ranks.y, wide.recent.y)
        assertFalse(narrow.singleRowToolbar || narrow.ranksBesideRecent)
        assertTrue(narrow.recent.y >= narrow.ranks.bottom)
        assertTrue(narrow.period.y >= narrow.rule.bottom)
        assertTrue(wide.playerTextRight < wide.visibilityLabelX)
        assertTrue(narrow.visibility.y > wide.visibility.y && narrow.player.height > wide.player.height)
    }

    /** 有狀態文字時卡片往下移，讓出文字的位置，卡片下界不變。 */
    @Test
    fun `the status line gets its own space`() {
        val plain = layout(width = 480)
        val status = layout(width = 480, hasStatus = true)

        assertTrue(status.contentTop > plain.contentTop)
        assertTrue(status.statusY >= status.humans.bottom && status.statusY < status.contentTop)
        assertEquals(plain.contentBottom, status.contentBottom)
        assertTrue(status.contentBottom <= status.frame.footerSlot(HistoryPageFrame.LAST_SLOT).y)
    }

    /**
     * 建立版面。
     *
     * @param width 視窗寬度。
     * @param ranks 名次數。
     * @param hasStatus 是否有狀態文字。
     * @return 版面。
     */
    private fun layout(width: Int, ranks: Int = 4, hasStatus: Boolean = false) = PlayerStatisticsLayout(
        windowWidth = width,
        windowHeight = 240,
        ruleLabelWidth = LABEL_WIDTH,
        periodLabelWidth = LABEL_WIDTH,
        humansLabelWidth = LABEL_WIDTH,
        visibilityLabelWidth = LABEL_WIDTH,
        hasStatus = hasStatus,
        rankCount = ranks,
        detailCount = DETAIL_COUNT,
    )

    /**
     * 兩個範圍是否沒有重疊。
     *
     * @param other 另一個範圍。
     * @return 沒有重疊時為 true。
     */
    private fun Bounds.isApartFrom(other: Bounds): Boolean = right <= other.x || other.right <= x || bottom <= other.y || other.bottom <= y

    private companion object {
        /** 標籤的文字寬度。 */
        const val LABEL_WIDTH = 18

        /** 詳細資訊的項目數。 */
        const val DETAIL_COUNT = 7
    }
}
