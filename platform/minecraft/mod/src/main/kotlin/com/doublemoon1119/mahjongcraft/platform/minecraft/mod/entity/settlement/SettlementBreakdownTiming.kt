package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 結算排名面板收付明細的展開時間，和牌與流局面板共用。
 *
 * - 排名動畫期間每位玩家只佔一行，名次落定的閃爍結束後，名稱下方的明細才往下展開。
 * - 有明細的面板多留 [EXTRA_READING_TICKS] 讓玩家看完，伺服器排定的舞台長度也據此計算。
 */
object SettlementBreakdownTiming {
    /** 名次落定後多久開始展開，與落定閃爍的長度相同。 */
    const val EXPAND_DELAY_TICKS = 14L

    /** 展開所需的 tick 數。 */
    const val EXPAND_TICKS = 8L

    /** 有明細時排名段落多留的 tick 數。 */
    const val EXTRA_READING_TICKS = 40L

    /**
     * 排名段落因明細多留的 tick 數。
     *
     * @param hasBreakdown 面板是否有任何明細。
     * @return 有明細時為 [EXTRA_READING_TICKS]，否則為 0。
     */
    fun extraTicks(hasBreakdown: Boolean): Long = if (hasBreakdown) EXTRA_READING_TICKS else 0L

    /**
     * 明細展開的進度，以平滑曲線從 0 到 1。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @param settledTick 同一時間軸上名次落定的 tick。
     * @return 展開進度。落定閃爍結束前為 0。
     */
    fun expansion(elapsed: Double, settledTick: Double): Float {
        val progress = ((elapsed - settledTick - EXPAND_DELAY_TICKS) / EXPAND_TICKS.toDouble()).coerceIn(0.0, 1.0)
        return (progress * progress * (3.0 - 2.0 * progress)).toFloat()
    }
}
