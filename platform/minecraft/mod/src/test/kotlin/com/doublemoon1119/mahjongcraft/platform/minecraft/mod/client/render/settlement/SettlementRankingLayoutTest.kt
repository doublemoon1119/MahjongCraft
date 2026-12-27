package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.DELTA
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.FACE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.NAME
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.RANK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.SCORE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementRankingColumnId.STATUS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 驗證結算排名面板的欄位配置與欄寬。 */
class SettlementRankingLayoutTest {
    /** 標準欄位依序排開，同組與跨組各用自己的間距。 */
    @Test
    fun `lays the standard columns out from left to right`() {
        val layout = layout(statusWidth = null, panelPadding = 12f)

        assertEquals(139f, layout.panelHalfWidth)
        assertEquals(SettlementRankingColumnSpan(left = -127f, width = 12f), layout[RANK])
        assertEquals(SettlementRankingColumnSpan(left = -108f, width = 10f), layout[FACE])
        assertEquals(SettlementRankingColumnSpan(left = -91f, width = 96f), layout[NAME])
        assertEquals(SettlementRankingColumnSpan(left = 14f, width = 48f), layout[SCORE])
        assertEquals(SettlementRankingColumnSpan(left = 71f, width = 56f), layout[DELTA])
    }

    /** 狀態欄插在名稱與分數之間，後面的欄位跟著右移。 */
    @Test
    fun `inserts the status column between the name and the score`() {
        val layout = layout(statusWidth = 50f, panelPadding = 8f)

        assertEquals(164.5f, layout.panelHalfWidth)
        assertEquals(-120.5f, layout[NAME].left)
        assertEquals(SettlementRankingColumnSpan(left = -15.5f, width = 50f), layout[STATUS])
        assertEquals(9.5f, layout[STATUS].centerX)
        assertEquals(43.5f, layout[SCORE].left)
        assertEquals(156.5f, layout[DELTA].right)
    }

    /** 指定的面板比內容寬時，多出的寬度平均加在不同組欄位之間，欄寬與同組間距不變。 */
    @Test
    fun `spreads extra width between the sections`() {
        val columns = SettlementRankingLayout.standardColumns(faceSize = 10f, scoreWidth = 48f, deltaWidth = 56f)
        val layout = SettlementRankingLayout.arrange(columns = columns, panelPadding = 12f, minPanelHalfWidth = 159f)

        assertEquals(159f, layout.panelHalfWidth)
        assertEquals(SettlementRankingColumnSpan(left = -147f, width = 12f), layout[RANK])
        assertEquals(SettlementRankingColumnSpan(left = -111f, width = 96f), layout[NAME])
        assertEquals(SettlementRankingColumnSpan(left = 14f, width = 48f), layout[SCORE])
        assertEquals(SettlementRankingColumnSpan(left = 91f, width = 56f), layout[DELTA])
    }

    /** 內容已經比指定的寬度寬時，版面不變。 */
    @Test
    fun `keeps the content width when it is already wide enough`() {
        val columns = SettlementRankingLayout.standardColumns(faceSize = 10f, scoreWidth = 48f, deltaWidth = 56f)
        val layout = SettlementRankingLayout.arrange(columns = columns, panelPadding = 12f, minPanelHalfWidth = 100f)

        assertEquals(139f, layout.panelHalfWidth)
        assertEquals(14f, layout[SCORE].left)
    }

    /** 第一欄與最後一欄到面板邊緣都剛好是留白寬度，面板左右對稱。 */
    @Test
    fun `leaves the panel padding on both sides`() {
        val layout = layout(statusWidth = 37f, panelPadding = 5f)

        assertEquals(-layout.panelHalfWidth + 5f, layout[RANK].left)
        assertEquals(layout.panelHalfWidth - 5f, layout[DELTA].right)
    }

    /** 不含狀態欄時查詢狀態欄會失敗，而不是回傳一個假的位置。 */
    @Test
    fun `has no status column unless one is given`() {
        assertFailsWith<NoSuchElementException> { layout(statusWidth = null, panelPadding = 12f)[STATUS] }
    }

    /** 選用欄位不存在時 [SettlementRankingLayout.find] 回傳 null，存在的欄位與索引取值相同。 */
    @Test
    fun `finds only the columns that are present`() {
        val layout = layout(statusWidth = null, panelPadding = 12f)

        assertEquals(139f, layout.panelHalfWidth)
        assertNull(layout.find(STATUS))
        assertEquals(layout[DELTA], layout.find(DELTA))
    }

    /** 只有一欄時不套用它的前置間距。 */
    @Test
    fun `ignores the leading gap of the first column`() {
        val layout = SettlementRankingLayout.arrange(
            columns = listOf(SettlementRankingColumn(SCORE, width = 20f, gapBefore = 30f)),
            panelPadding = 4f,
        )

        assertEquals(14f, layout.panelHalfWidth)
        assertEquals(SettlementRankingColumnSpan(left = -10f, width = 20f), layout[SCORE])
    }

    /** 欄寬隨最寬的內容成長，並加上兩側留白。 */
    @Test
    fun `grows a column with its widest content`() {
        assertEquals(72f, SettlementRankingLayout.contentColumnWidth(listOf(30f, 60f, 45f), padding = 6f, minWidth = 48f))
    }

    /** 內容較窄或沒有內容時維持最小寬度。 */
    @Test
    fun `keeps the minimum width for narrow or no content`() {
        assertEquals(48f, SettlementRankingLayout.contentColumnWidth(listOf(20f), padding = 6f, minWidth = 48f))
        assertEquals(48f, SettlementRankingLayout.contentColumnWidth(emptyList(), padding = 6f, minWidth = 48f))
    }

    /** 分數增減：正數帶加號，負數保留負號，零顯示正負零。 */
    @Test
    fun `formats a score delta with its sign`() {
        assertEquals("+8000", SettlementRankingLayout.formatDelta(8000))
        assertEquals("-3900", SettlementRankingLayout.formatDelta(-3900))
        assertEquals("±0", SettlementRankingLayout.formatDelta(0))
    }

    /**
     * 以共用欄位建立結算排名版面。
     *
     * @param statusWidth 狀態欄寬。null 表示不顯示狀態欄。
     * @param panelPadding 面板左右留白寬度。
     * @return 使用固定頭像、分數及增減欄寬的版面。
     */
    private fun layout(
        statusWidth: Float?,
        panelPadding: Float,
    ) = SettlementRankingLayout.arrange(
        columns = SettlementRankingLayout.standardColumns(
            faceSize = 10f,
            scoreWidth = 48f,
            deltaWidth = 56f,
            statusWidth = statusWidth,
        ),
        panelPadding = panelPadding,
    )
}
