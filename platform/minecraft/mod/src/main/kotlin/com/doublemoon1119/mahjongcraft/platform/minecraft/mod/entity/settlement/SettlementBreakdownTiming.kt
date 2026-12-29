package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming.TURN_BASE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming.TURN_LINE_TICKS

/**
 * 結算排名面板收付明細的輪流展開時間，和牌與流局面板共用。
 *
 * - 排名動畫期間每位玩家只佔一行。名次落定的閃爍結束後，有明細的玩家依最後名次輪流展開明細，一次只展開一位。
 * - 每位玩家輪到的時間是 [TURN_BASE_TICKS] 加上每行 [TURN_LINE_TICKS]；面板因此多留這些時間，伺服器排定的舞台長度也據此計算。
 * - 輪完一次後從第一位重新輪起，直到面板淡出；玩家看著時的暫停與跳轉見 [SettlementBreakdownFocus]。
 */
object SettlementBreakdownTiming {
    /** 名次落定後多久開始第一位的展開，與落定閃爍的長度相同。 */
    const val EXPAND_DELAY_TICKS = 14L

    /** 一位玩家的明細展開或收起所需的 tick 數。 */
    const val EXPAND_TICKS = 8L

    /** 每位玩家輪到時的基本時間。 */
    const val TURN_BASE_TICKS = 30L

    /** 每行明細多給的閱讀時間。 */
    const val TURN_LINE_TICKS = 10L

    /**
     * 一位玩家輪到的時間。
     *
     * @param lineCount 這位玩家的明細行數。
     * @return 輪到的 tick 數。沒有明細時為 0，不會輪到。
     */
    fun turnTicks(lineCount: Int): Long = if (lineCount > 0) TURN_BASE_TICKS + TURN_LINE_TICKS * lineCount else 0L

    /**
     * 排名段落因輪流展開多留的 tick 數。
     *
     * @param lineCounts 每位玩家的明細行數。
     * @return 所有玩家輪到的時間總和。
     */
    fun extraTicks(lineCounts: List<Int>): Long = lineCounts.sumOf(::turnTicks)

    /**
     * 依明細輪流展開的順序（最後名次）排列的玩家與明細行數。
     *
     * @param players 排名面板上的玩家。
     * @return 依最後名次排列的玩家識別碼與明細行數。
     */
    fun turnOrder(players: List<SettlementRankingSnapshot>): List<Pair<String, Int>> = players.sortedBy { it.currentRank }.map { it.playerId to it.paymentReasons.size }

    /**
     * 從 0 到 1 的平滑展開進度。
     *
     * @param sinceChange 這次展開或收起開始後經過的 tick。
     * @return 平滑後的進度。
     */
    fun smoothProgress(sinceChange: Double): Float {
        val progress = (sinceChange / EXPAND_TICKS.toDouble()).coerceIn(0.0, 1.0)
        return (progress * progress * (3.0 - 2.0 * progress)).toFloat()
    }
}
