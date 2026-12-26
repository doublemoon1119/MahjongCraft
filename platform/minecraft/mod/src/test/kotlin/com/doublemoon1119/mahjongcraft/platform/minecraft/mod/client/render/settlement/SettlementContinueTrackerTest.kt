package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** [SettlementContinueTracker] 判斷點擊與提示的測試。 */
class SettlementContinueTrackerTest {
    private val tracker = SettlementContinueTracker()
    private val pages = listOf(
        SettlementPage(index = 0, startTick = 0L, fadeOutTick = 100L),
        SettlementPage(index = 1, startTick = 112L, fadeOutTick = 250L),
    )

    /**
     * 畫一次面板。
     *
     * @param elapsed 面板開始後經過的 tick。
     * @param clicks 點過幾次。
     * @param onPlayer 最近一次點在玩家上。
     * @return 這次表示看完的頁。
     */
    private fun update(elapsed: Double, clicks: Int, onPlayer: Boolean = false): Int? = tracker.update(pages, elapsed, clicks, onPlayer)

    /** 面板出現之前的點擊不算，點空白處才算看完，同一頁只送一次。 */
    @Test
    fun `a blank click confirms the page once`() {
        assertNull(update(elapsed = 20.0, clicks = 3))
        assertEquals(SettlementContinuePrompt.CONTINUE, tracker.prompt)
        assertEquals(0, update(elapsed = 30.0, clicks = 4))
        assertNull(update(elapsed = 31.0, clicks = 4))
        assertNull(update(elapsed = 32.0, clicks = 5))
    }

    /** 點玩家查看明細，以及剛換頁半秒內的點擊，都不算看完。 */
    @Test
    fun `clicks on a player and early clicks do not confirm`() {
        update(elapsed = 0.0, clicks = 0)
        assertNull(update(elapsed = 5.0, clicks = 1))
        assertNull(update(elapsed = 40.0, clicks = 2, onPlayer = true))
        assertEquals(SettlementContinuePrompt.CONTINUE, tracker.prompt)
        assertEquals(0, update(elapsed = 41.0, clicks = 3))
    }

    /** 看完後過半秒還沒換頁才顯示等待，換頁後重新可以點。 */
    @Test
    fun `waiting appears only when the page does not turn soon`() {
        update(elapsed = 0.0, clicks = 0)
        update(elapsed = 30.0, clicks = 1)
        assertNull(tracker.prompt)
        update(elapsed = 39.0, clicks = 1)
        assertNull(tracker.prompt)
        update(elapsed = 40.0, clicks = 1)
        assertEquals(SettlementContinuePrompt.WAITING, tracker.prompt)
        update(elapsed = 105.0, clicks = 1)
        assertEquals(SettlementContinuePrompt.WAITING, tracker.prompt)
        update(elapsed = 112.0, clicks = 1)
        assertEquals(SettlementContinuePrompt.CONTINUE, tracker.prompt)
        assertEquals(1, update(elapsed = 130.0, clicks = 2))
    }

    /** 馬上換頁時，淡出期間不閃過等待的文字。 */
    @Test
    fun `turning the page at once never shows waiting`() {
        update(elapsed = 0.0, clicks = 0)
        update(elapsed = 30.0, clicks = 1)
        update(elapsed = 100.0, clicks = 1)
        assertNull(tracker.prompt)
        update(elapsed = 111.0, clicks = 1)
        assertNull(tracker.prompt)
    }
}
