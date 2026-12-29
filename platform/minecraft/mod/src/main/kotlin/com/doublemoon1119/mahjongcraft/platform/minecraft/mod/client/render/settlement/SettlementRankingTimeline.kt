package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

/**
 * 排名頁這一刻的播放進度。時間都在同一條時間軸上。
 *
 * @property elapsed 目前的 tick。
 * @property scoreProgress 分數與名次變化的進度，0 到 1。
 * @property settledTick 名次落定的 tick。
 * @property rowRevealTick 第幾列開始出現的 tick。
 */
internal data class SettlementRankingTimeline(
    val elapsed: Double,
    val scoreProgress: Double,
    val settledTick: Double,
    val rowRevealTick: (Int) -> Double,
) {
    /**
     * 一列出現的進度。
     *
     * @param index 第幾列。
     * @return 0 到 1 的進度。
     */
    fun reveal(index: Int): Float = ((elapsed - rowRevealTick(index)) / ROW_REVEAL_TICKS).coerceIn(0.0, 1.0).toFloat()

    companion object {
        /** 一列從開始出現到完全出現的時間。 */
        const val ROW_REVEAL_TICKS: Double = 6.0
    }
}
