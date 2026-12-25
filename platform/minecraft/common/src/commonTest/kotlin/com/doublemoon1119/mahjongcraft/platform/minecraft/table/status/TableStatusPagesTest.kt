package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證桌面局況面板的分頁、提示淡入淡出與捲動。 */
class TableStatusPagesTest {
    /** 剩餘張數固定在下方，其餘文字每頁兩行，翻完回到第一頁。 */
    @Test
    fun `text is split into pages without the remaining count`() {
        val lines = List(3) { RoundInfoLine("example:line_$it") }
        val pages = TableStatusPages.of(lines + remaining(70), hasObjects = false)

        assertEquals(70, pages.remainingCount)
        assertEquals(listOf(TableStatusPages.Page.Text(lines.take(2)), TableStatusPages.Page.Text(lines.drop(2))), pages.pages)
        assertEquals(pages.pages.first(), pages.pageAt(2))
    }

    /** 桌子中央有物件時第一頁讓給物件。規則沒有提供文字時仍能切換到只有張數的一頁。 */
    @Test
    fun `objects come first when the center has any`() {
        val pages = TableStatusPages.of(listOf(remaining(3)), hasObjects = true)

        assertEquals(TableStatusPages.Page.Objects, pages.pageAt(0))
        assertEquals(TableStatusPages.Page.Text(emptyList()), pages.pageAt(1))
        assertNull(TableStatusPages.of(emptyList(), hasObjects = false).remainingCount)
    }

    /** 換人時舊的淡出、新的淡入。沒有輪到特定一家時全部淡出。 */
    @Test
    fun `turn marker fades between seats`() {
        val fade = TurnMarkerFade()
        repeat(20) { fade.tick(0) }
        assertEquals(1f, fade.opacityOf(0, 1f))
        repeat(5) { fade.tick(2) }
        assertEquals(0.5f, fade.opacityOf(0, 1f), 0.001f)
        assertEquals(0.5f, fade.opacityOf(2, 1f), 0.001f)
        assertEquals(0.45f, fade.opacityOf(2, 0.5f), 0.001f)
        repeat(20) { fade.tick(null) }
        assertEquals(List(4) { 0f }, List(4) { fade.opacityOf(it, 1f) })
    }

    /** 放得下時不捲動。放不下時從頭捲到尾，兩端都停留，再從頭開始。 */
    @Test
    fun `long text scrolls from the start to the end`() {
        val starts = (0L until 12_000L step 300L).map { TextMarquee.startAt(lastStart = 3, millis = it) }

        assertEquals(0, TextMarquee.startAt(lastStart = 0, millis = 5_000))
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 2, 3, 3, 3, 3), starts.take(11))
        assertEquals(starts.take(11), starts.drop(11).take(11))
    }

    /** 剩餘張數的文字行。 */
    private fun remaining(count: Int) = RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(count)))
}
