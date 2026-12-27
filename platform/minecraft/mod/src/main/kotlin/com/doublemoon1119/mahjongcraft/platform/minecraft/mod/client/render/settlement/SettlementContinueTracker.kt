package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPage

/** 一面結算面板上，本機玩家看完了哪一頁。每次畫面呼叫一次 [update]。 */
internal class SettlementContinueTracker {
    /** 上一次看到的點擊次數。還沒看過時為 null。 */
    private var seenClicks: Int? = null

    /** 看完的頁。還沒看完任何一頁時為 null。 */
    private var confirmedPage: Int? = null

    /** 看完的時刻，從面板開始起算。 */
    private var confirmedAt = 0.0

    /** 這一刻的提示。沒有提示時為 null。 */
    var prompt: SettlementContinuePrompt? = null
        private set

    /**
     * 處理點擊並決定提示。
     *
     * - 表示看完之後先不顯示提示，過了 [WAITING_DELAY_TICKS] 還沒換頁才顯示正在等其他玩家：只有自己一個人時馬上就換頁，
     *   不會閃過等待的文字。
     * - 面板淡出時維持淡出前的提示。
     *
     * @param pages 面板的每一頁。
     * @param elapsed 面板開始後經過的 tick。
     * @param clicks 點過結算面板幾次，和上一次不同才算點了一次。
     * @param onPlayer 最近一次點在可以查看明細的玩家上，不算看完。
     * @return 這次點擊表示看完了哪一頁。沒有時為 null。
     */
    fun update(pages: List<SettlementPage>, elapsed: Double, clicks: Int, onPlayer: Boolean): Int? {
        val clicked = seenClicks.let { it != null && it != clicks }
        seenClicks = clicks
        val page = SettlementPage.shownAt(pages, elapsed)
        if (page == null) {
            prompt = null
            return null
        }
        val confirmed = clicked && !onPlayer && page.index != confirmedPage && page.acceptsClick(elapsed)
        if (confirmed) {
            confirmedPage = page.index
            confirmedAt = elapsed
        }
        when {
            page.index != confirmedPage -> prompt = SettlementContinuePrompt.CONTINUE
            elapsed < page.fadeOutTick -> prompt = SettlementContinuePrompt.WAITING.takeIf { elapsed - confirmedAt >= WAITING_DELAY_TICKS }
        }
        return page.index.takeIf { confirmed }
    }

    private companion object {
        /** 表示看完之後多久還沒換頁，才顯示正在等其他玩家。 */
        const val WAITING_DELAY_TICKS = 10.0
    }
}
