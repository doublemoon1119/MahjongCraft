package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
                    listOf(layout.player, layout.headline, layout.ranks, layout.recent, layout.win, layout.details, assertNotNull(layout.patterns)),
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
                assertEquals(assertNotNull(layout.patterns).bottom, layout.cardsHeight)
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

    /** 收合時一列最多八個，其餘以「+N」表示；展開後全部顯示並換行，都在玩家卡片內且不碰到按鈕。 */
    @Test
    fun `badges stay inside the player card`() {
        listOf(320, 480, 960).forEach { width ->
            listOf(1, 8, 9, 40).forEach { count ->
                listOf(false, true).forEach { expanded ->
                    val layout = layout(width = width, badges = count, badgesExpanded = expanded)
                    val row = layout.badges
                    val parts = List(row.shownCount, row::badge) + listOfNotNull(row.toggle)
                    parts.forEachIndexed { index, part ->
                        assertTrue(part.x >= layout.player.x + PlayerStatisticsLayout.CARD_PADDING && part.right <= layout.player.right - PlayerStatisticsLayout.CARD_PADDING, "$width: $part")
                        assertTrue(part.y >= layout.visibility.bottom && part.bottom < layout.player.bottom, "$width: $part")
                        parts.drop(index + 1).forEach { assertTrue(part.isApartFrom(it), "$width: $part $it") }
                    }
                    assertEquals(count, row.shownCount + row.hiddenCount)
                    if (expanded) assertEquals(0, row.hiddenCount) else assertEquals(minOf(count, StatisticsBadgeRow.COLLAPSED_COUNT), row.shownCount)
                    assertEquals(count > StatisticsBadgeRow.COLLAPSED_COUNT, row.toggle != null)
                    assertEquals(row.shownCount - 1, row.badge(row.shownCount - 1).let { row.badgeAt(it.x.toDouble(), it.y.toDouble()) })
                }
            }
            assertEquals(layout(width = width).player.height + StatisticsBadgeRow.SIZE + 4, layout(width = width, badges = 1).player.height)
        }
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

    /** 和牌卡片在名次與詳細資訊之間，和牌條目在最下方並隨展開的項目數變高。 */
    @Test
    fun `win cards stack and patterns expand`() {
        listOf(320, 960).forEach { width ->
            val collapsed = layout(width)
            val expanded = layout(width, patterns = 7)
            val patterns = assertNotNull(expanded.patterns)

            assertTrue(collapsed.win.y >= collapsed.recent.bottom && collapsed.win.bottom <= collapsed.details.y)
            assertTrue(collapsed.winTextY + 2 * PlayerStatisticsLayout.WIN_LINE_HEIGHT <= collapsed.win.bottom)
            assertEquals(collapsed.patternsHeader, collapsed.patterns)
            assertTrue(collapsed.details.bottom < patterns.y)
            assertTrue((0 until 7).all { index -> assertNotNull(expanded.pattern(index)).let { it.y >= assertNotNull(expanded.patternsHeader).bottom && it.bottom <= patterns.bottom } })
            assertEquals(patterns.bottom, expanded.cardsHeight)
            assertNull(layout(width, patterns = null).patterns)
        }
    }

    /**
     * 建立版面。
     *
     * @param width 視窗寬度。
     * @param ranks 名次數。
     * @param hasStatus 是否有狀態文字。
     * @param patterns 展開後的和牌條目數。
     * @param badges 徽章數。
     * @param badgesExpanded 是否展開全部徽章。
     * @return 版面。
     */
    private fun layout(width: Int, ranks: Int = 4, hasStatus: Boolean = false, patterns: Int? = 0, badges: Int = 0, badgesExpanded: Boolean = false) = PlayerStatisticsLayout(
        windowWidth = width,
        windowHeight = 240,
        ruleLabelWidth = LABEL_WIDTH,
        periodLabelWidth = LABEL_WIDTH,
        humansLabelWidth = LABEL_WIDTH,
        visibilityLabelWidth = LABEL_WIDTH,
        hasStatus = hasStatus,
        rankCount = ranks,
        detailCount = DETAIL_COUNT,
        winTilesHeight = 24,
        winLineCount = 2,
        patternCount = patterns,
        badgeCount = badges,
        badgesExpanded = badgesExpanded,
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
