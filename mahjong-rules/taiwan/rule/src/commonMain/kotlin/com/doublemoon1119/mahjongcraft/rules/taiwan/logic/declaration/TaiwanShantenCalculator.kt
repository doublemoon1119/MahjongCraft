package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.declaration

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardMeldSearch
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes

/**
 * 台灣麻將規則的向聽數計算器。
 *
 * 負責根據台灣麻將的規則（標準型：5面子 + 1雀頭）分析手牌。
 */
class TaiwanShantenCalculator : ShantenCalculator {
    /**
     * 計算給定手牌在台灣麻將規則下的向聽數。
     *
     * @param hand 待分析的玩家手牌。
     * @return 包含計算結果的 [ShantenResult]。
     */
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    override fun calculate(hand: Hand): ShantenResult {
        // 統計手牌中每種牌的數量
        val counts = IntArray(34)
        hand.standingTiles.forEach { identifiedTile ->
            val tileKey = when (val tile = identifiedTile.tile) {
                is Tile.Numeric -> tile
                is Tile.Extension -> if (TaiwanTileTypes.isFlower(tile)) return@forEach else tile
                else -> tile
            }
            StandardMeldSearch.indexOf(tileKey)?.let { index ->
                counts[index]++
            }
        }

        // 獲取已副露的面子數
        val exposedMeldsCount = hand.exposedMelds.size

        val meldSearch = StandardMeldSearch(targetMelds = 5)
        val shanten = meldSearch.standardShanten(counts, exposedMeldsCount)
        if (shanten < 0) return ShantenResult.Complete
        if (shanten > 0) return ShantenResult.NotTenpai(shanten)

        // 立牌裡已經有四張的牌不能再等第五張。
        val winningTiles = counts.indices.filter { index ->
            if (counts[index] >= 4) return@filter false
            counts[index]++
            val complete = meldSearch.standardShanten(counts, exposedMeldsCount) < 0
            counts[index]--
            complete
        }
        return ShantenResult.Tenpai(winningTiles.map(StandardMeldSearch::tileAt))
    }
}
