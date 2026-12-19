package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming.TURN_BASE_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming.TURN_LINE_TICKS

/**
 * 結算排名面板收付明細的輪流展開時間，和牌與流局面板共用。
 *
 * - 排名動畫期間每位玩家只佔一行。名次落定的閃爍結束後，有明細的玩家依最後名次輪流展開明細，一次只展開一位。
 * - 每位玩家輪到的時間是 [TURN_BASE_TICKS] 加上每行 [TURN_LINE_TICKS]；面板因此多留這些時間，伺服器排定的舞台長度也據此計算。
 * - 輪完之後最後一位維持展開，直到面板淡出。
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
     * 自動輪流時目前輪到的玩家。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @param settledTick 同一時間軸上名次落定的 tick。
     * @param lineCounts 依輪流順序（最後名次）排列的每位玩家明細行數。
     * @return 輪到的玩家在 [lineCounts] 中的位置。還沒開始或沒有人有明細時為 null；輪完之後為最後一位有明細的玩家。
     */
    fun autoTurn(elapsed: Double, settledTick: Double, lineCounts: List<Int>): Int? {
        var start = settledTick + EXPAND_DELAY_TICKS
        if (elapsed < start) return null
        var last: Int? = null
        lineCounts.forEachIndexed { index, lineCount ->
            if (lineCount <= 0) return@forEachIndexed
            last = index
            start += turnTicks(lineCount)
            if (elapsed < start) return index
        }
        return last
    }

    /**
     * 一位玩家的輪次開始的時間。
     *
     * @param index 玩家在 [lineCounts] 中的位置。
     * @param settledTick 面板時間軸上名次落定的 tick。
     * @param lineCounts 依輪流順序排列的每位玩家明細行數。
     * @return 輪次開始的 tick。
     */
    fun turnStart(index: Int, settledTick: Double, lineCounts: List<Int>): Double = settledTick + EXPAND_DELAY_TICKS + lineCounts.take(index).sumOf(::turnTicks)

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
