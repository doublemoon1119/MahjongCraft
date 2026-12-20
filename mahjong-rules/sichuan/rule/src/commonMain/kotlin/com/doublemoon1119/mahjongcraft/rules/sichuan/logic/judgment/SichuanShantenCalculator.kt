package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardMeldSearch
import kotlin.math.min

/**
 * 四川麻將的向聽數計算器，只看牌形，不看缺門。
 *
 * - 標準型：四組面子（含副露）加一對將。
 * - 七對：沒有副露時，七組對子；四張相同的牌算兩對。
 *
 * @property sevenPairs 是否承認七對。
 */
class SichuanShantenCalculator(
    private val sevenPairs: Boolean,
) : ShantenCalculator {
    override fun calculate(hand: Hand): ShantenResult {
        val counts = countsOf(hand.standingTiles)
        val exposedMelds = hand.exposedMelds.size
        val shanten = shanten(counts, exposedMelds)
        if (shanten < 0) return ShantenResult.Complete
        if (shanten > 0) return ShantenResult.NotTenpai(shanten)
        // 副露與暗槓裡的牌也是自己手上的牌，四張都在手上的牌不能再等第五張。
        val held = countsOf(hand.allTiles)
        val waits = (0 until NUMERIC_KINDS).filter { index ->
            if (held[index] >= COPIES_PER_TILE) return@filter false
            counts[index]++
            val complete = shanten(counts, exposedMelds) < 0
            counts[index]--
            complete
        }
        // 只差手上已有四張的牌時，要先換掉一張牌才可能和牌，跟一向聽相同。
        if (waits.isEmpty()) return ShantenResult.NotTenpai(1)
        return ShantenResult.Tenpai(waits.map(StandardMeldSearch::tileAt))
    }

    /**
     * 標準型與七對（承認時）向聽數的較小值。
     *
     * @param counts 34 格的立牌計數。
     * @param exposedMelds 已副露的面子數。
     * @return 向聽數。和牌時為 -1。
     */
    private fun shanten(counts: IntArray, exposedMelds: Int): Int {
        val standard = StandardMeldSearch(targetMelds = STANDARD_TARGET_MELDS).standardShanten(counts, exposedMelds)
        if (!sevenPairs || exposedMelds > 0) return standard
        return min(standard, sevenPairsShanten(counts))
    }

    /**
     * 七對的向聽數：還差幾對，四張相同的牌算兩對。
     *
     * @param counts 34 格的立牌計數。
     * @return 七對向聽數。和牌時為 -1。
     */
    private fun sevenPairsShanten(counts: IntArray): Int = PAIRS_FOR_SEVEN_PAIRS - 1 - counts.sumOf { it / 2 }.coerceAtMost(PAIRS_FOR_SEVEN_PAIRS)

    /**
     * 牌張的 34 格計數。四川麻將只有數牌，其他牌不計入。
     *
     * @param tiles 要計數的牌張。
     * @return 計數陣列。
     */
    private fun countsOf(tiles: List<IdentifiedTile>): IntArray {
        val counts = IntArray(TILE_KINDS)
        tiles.forEach { tile ->
            if (tile.tile is Tile.Numeric) StandardMeldSearch.indexOf(tile.tile)?.let { counts[it]++ }
        }
        return counts
    }

    private companion object {
        /** 一般和牌所需的面子數。 */
        const val STANDARD_TARGET_MELDS = 4

        /** 七對的對子數。 */
        const val PAIRS_FOR_SEVEN_PAIRS = 7

        /** 計數陣列的格數。 */
        const val TILE_KINDS = 34

        /** 數牌的種類數，排在計數陣列最前面。 */
        const val NUMERIC_KINDS = 27

        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4
    }
}
