package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardMeldSearch
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces

/**
 * 國標麻將的向聽數計算器，只看牌型，不看起和番數。
 *
 * 包含四副牌加雀頭、組合龍、七對、十三么與不靠的牌型。花牌不計入。
 */
class GuobiaoShantenCalculator : ShantenCalculator {
    override fun calculate(hand: Hand): ShantenResult {
        val counts = countsOf(hand.standingTiles.map { it.tile })
        val exposedCount = hand.melds.size
        val shanten = shanten(counts, exposedCount)
        if (shanten < 0) return ShantenResult.Complete
        if (shanten > 0) return ShantenResult.NotTenpai(shanten)
        // 副露與暗槓裡的牌也是自己手上的牌，四張都在手上的牌不能再等第五張。
        val held = countsOf(hand.allTiles.map { it.tile })
        val waits = GuobiaoTileFaces.ALL.filter { tile ->
            val index = searchIndexOf(tile)
            if (held[index] >= COPIES_PER_TILE) return@filter false
            counts[index]++
            val isComplete = shanten(counts, exposedCount) < 0
            counts[index]--
            isComplete
        }
        // 只差手上已有四張的牌時，要先換掉一張牌才可能和牌，跟一向聽相同。
        return if (waits.isEmpty()) ShantenResult.NotTenpai(1) else ShantenResult.Tenpai(waits)
    }

    /**
     * 取得各種牌型中最小的向聽數。
     *
     * @param counts 各牌面的立牌張數。
     * @param exposedCount 已宣告的副露數，包含暗槓。
     * @return 向聽數。牌型完整時為 -1。
     */
    private fun shanten(counts: IntArray, exposedCount: Int): Int {
        var best = StandardMeldSearch(targetMelds = STANDARD_GROUPS).standardShanten(counts, exposedCount)
        if (exposedCount == 0) {
            val pairShanten = PAIRS - 1 - counts.sumOf { it / 2 }
            val orphanShanten = ORPHAN_KINDS - ORPHANS.count { counts[it] > 0 } - (if (ORPHANS.any { counts[it] > 1 }) 1 else 0)
            val honorCount = HONORS.count { counts[it] > 0 }
            val knittedCount = honorCount + KNITTED_STRAIGHTS.maxOf { straight -> straight.count { counts[it] > 0 } }
            best = minOf(best, pairShanten, orphanShanten, UNPAIRED_KINDS - 1 - knittedCount)
        }
        return if (exposedCount > 1) best else knittedStraightShanten(counts, exposedCount, best)
    }

    /**
     * 計算組合龍加一副牌與雀頭的向聽數。
     *
     * @param counts 各牌面的立牌張數。
     * @param exposedCount 已宣告的副露數。
     * @param limit 其他牌型的向聽數，不可能更小時不再計算。
     * @return 與 [limit] 相比較小的向聽數。
     */
    private fun knittedStraightShanten(counts: IntArray, exposedCount: Int, limit: Int): Int {
        var best = limit
        KNITTED_STRAIGHTS.forEach { straight ->
            val missing = straight.count { counts[it] == 0 }
            if (missing - 1 >= best) return@forEach
            val rest = counts.copyOf()
            straight.forEach { if (rest[it] > 0) rest[it]-- }
            best = minOf(best, missing + StandardMeldSearch(targetMelds = 1).standardShanten(rest, exposedCount))
        }
        return best
    }

    /**
     * 計算各牌面的張數。花牌不計入。
     *
     * @param tiles 要計數的牌。
     * @return 依共用拆牌順序排列的張數。
     */
    private fun countsOf(tiles: List<Tile>): IntArray {
        val counts = IntArray(TILE_KINDS)
        tiles.forEach { tile -> StandardMeldSearch.indexOf(tile)?.let { counts[it]++ } }
        return counts
    }

    private companion object {
        /** 一般牌型的組合數。 */
        const val STANDARD_GROUPS: Int = 4

        /** 七對的對子數。 */
        const val PAIRS: Int = 7

        /** 十三么的牌面種類數。 */
        const val ORPHAN_KINDS: Int = 13

        /** 不靠牌型的牌面種類數。 */
        const val UNPAIRED_KINDS: Int = 14

        /** 數牌與字牌的種類數。 */
        const val TILE_KINDS: Int = 34

        /** 每種牌的張數。 */
        const val COPIES_PER_TILE: Int = 4

        /** 十三么的牌面在計數陣列中的位置。 */
        val ORPHANS: List<Int> = GuobiaoTileFaces.ORPHANS.map(::searchIndexOf)

        /** 字牌在計數陣列中的位置。 */
        val HONORS: List<Int> = GuobiaoTileFaces.HONORS.map(::searchIndexOf)

        /** 六種組合龍的牌面在計數陣列中的位置。 */
        val KNITTED_STRAIGHTS: List<List<Int>> = GuobiaoTileFaces.KNITTED_STRAIGHTS.map { straight -> straight.map(::searchIndexOf) }

        /**
         * 取得牌面在共用拆牌順序中的位置。
         *
         * @param tile 數牌或字牌。
         * @return 計數陣列的位置。
         */
        fun searchIndexOf(tile: Tile): Int = requireNotNull(StandardMeldSearch.indexOf(tile)) { "Not a numeric or honor tile: $tile" }
    }
}
