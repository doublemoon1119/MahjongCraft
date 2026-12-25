package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardMeldSearch
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileFaces

/** 香港麻將的向聽數計算器，只看四副牌加一對眼與十三么的牌型，不看起糊番數。花牌不計入。 */
class HongKongShantenCalculator : ShantenCalculator {
    override fun calculate(hand: Hand): ShantenResult {
        val counts = countsOf(hand.standingTiles.map { it.tile })
        val meldCount = hand.melds.size
        val current = shanten(counts, meldCount)
        if (current != 0) return if (current < 0) ShantenResult.Complete else ShantenResult.NotTenpai(current)
        // 副露裡的牌也算自己手上的牌，四張都在自己手上時不能再等第五張。
        val held = countsOf(hand.allTiles.map { it.tile })
        val waits = HongKongTileFaces.ALL.filter { face ->
            val index = checkNotNull(StandardMeldSearch.indexOf(face))
            held[index] < COPIES_PER_TILE && shanten(counts.copyOf().also { it[index]++ }, meldCount) < 0
        }
        // 只差自己已有四張的牌時，要先換掉一張才可能食糊，和一向聽相同。
        return if (waits.isEmpty()) ShantenResult.NotTenpai(1) else ShantenResult.Tenpai(waits)
    }

    /**
     * 取得兩種牌型中較小的向聽數。
     *
     * @param counts 各牌面的立牌張數。
     * @param meldCount 副露數，包含暗槓。
     * @return 向聽數。牌型完整時為 -1。
     */
    private fun shanten(counts: IntArray, meldCount: Int): Int {
        val standard = StandardMeldSearch(targetMelds = GROUP_COUNT).standardShanten(counts, meldCount)
        if (meldCount > 0) return standard
        val orphanCounts = ORPHAN_INDICES.map { counts[it] }
        val orphans = ORPHAN_INDICES.size - orphanCounts.count { it > 0 } - (if (orphanCounts.any { it > 1 }) 1 else 0)
        return minOf(standard, orphans)
    }

    /**
     * 計算各牌面的張數。花牌不計入。
     *
     * @param tiles 要計數的牌。
     * @return 依共用拆牌順序排列的張數。
     */
    private fun countsOf(tiles: List<Tile>): IntArray = IntArray(HongKongTileFaces.ALL.size).also { counts ->
        tiles.mapNotNull(StandardMeldSearch::indexOf).forEach { counts[it]++ }
    }

    private companion object {
        /** 一副牌的組合數，不含眼。 */
        const val GROUP_COUNT: Int = 4

        /** 每種牌的張數。 */
        const val COPIES_PER_TILE: Int = 4

        /** 十三么的牌面在計數陣列中的位置。 */
        val ORPHAN_INDICES: List<Int> = HongKongTileFaces.ORPHANS.map { checkNotNull(StandardMeldSearch.indexOf(it)) }
    }
}
