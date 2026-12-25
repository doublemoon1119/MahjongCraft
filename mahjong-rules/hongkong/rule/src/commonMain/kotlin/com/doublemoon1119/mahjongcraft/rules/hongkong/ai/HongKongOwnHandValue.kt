package com.doublemoon1119.mahjongcraft.rules.hongkong.ai

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPoints
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 估計自己一手還沒聽牌的牌值多少分，讓電腦玩家在前期就往達得到起糊番數的方向打。
 *
 * 比較不拘牌型、平糊、混一色、清一色、對對糊、混一色對對糊六條路線。每條路線以做得到的番數計分，
 * 再依還缺多少張牌打折，取最高的一條。
 *
 * @property minimumFan 起糊番數。
 * @param pointScale 番數增加時分數的倍率。
 */
internal class HongKongOwnHandValue(private val minimumFan: Int, pointScale: HongKongPointScale) {
    /** 把番數換成分數的分數表。 */
    private val handPoints = HongKongPoints(pointScale)

    /**
     * 估計 [player] 的手牌。
     *
     * @param player 看得到手牌的玩家。
     * @param sureFan 不必再湊牌型就有的番數，例如花牌、無花與門前清。
     * @param honorFan 每種字牌組成刻子時的番數。
     * @return 打折後的分數，至少為 1。
     */
    fun estimate(player: MahjongPlayerSnapshot, sureFan: Int, honorFan: (Tile) -> Int): Int {
        val standing = player.hand.standingTiles.distinctBy { it.id }.mapNotNull { it.tile }
        val melds = player.hand.melds.map { meld -> Group(meld.tiles.firstNotNullOf { it.tile }, meld.type == MeldType.Chi) }
        val counts = standing.groupingBy { it }.eachCount()
        val triplets = melds.filterNot { it.isSequence }.map { it.face } + counts.filterValues { it >= TRIPLET }.keys
        val honors = Honors(
            ready = triplets.sumOf(honorFan),
            pairs = counts.filterValues { it == PAIR }.keys.map(honorFan).filter { it > 0 }.sortedDescending(),
        )
        val halfFlush = missingForFlush(standing, melds, allowsHonors = true)
        val fullFlush = missingForFlush(standing, melds, allowsHonors = false)
        val allTriplets = missingForTriplets(counts, melds)
        val routes = listOfNotNull(
            Route(sureFan, missing = 0, honors = honors),
            Route(sureFan + HongKongFanType.AllSequences.fan, missing = 0, honors = Honors.NONE).takeIf { melds.all { it.isSequence } },
            halfFlush?.let { Route(sureFan + HongKongFanType.HalfFlush.fan, it, honors) },
            fullFlush?.let { Route(sureFan + HongKongFanType.FullFlush.fan, it, Honors.NONE) },
            allTriplets?.let { Route(sureFan + HongKongFanType.AllTriplets.fan, it, honors) },
            // 換掉的牌常常同時補進刻子，因此取較多的一邊，不相加。
            if (halfFlush == null || allTriplets == null) null else Route(sureFan + HongKongFanType.HalfFlush.fan + HongKongFanType.AllTriplets.fan, maxOf(halfFlush, allTriplets), honors),
        )
        return routes.maxOf(::pointsOf).roundToInt().coerceAtLeast(1)
    }

    /**
     * 計算一條路線打折後的分數。番數不足時先用對子湊番子，再不足時以自摸與其他番子補。
     *
     * @param route 路線。
     * @return 打折後的分數。
     */
    private fun pointsOf(route: Route): Double {
        var fan = route.fan + route.honors.ready
        var missing = route.missing
        for (pair in route.honors.pairs) {
            if (fan >= minimumFan) break
            fan += pair
            missing++
        }
        val shortage = (minimumFan - fan).coerceAtLeast(0)
        val points = handPoints.forDiscard((fan + shortage).coerceIn(1, HongKongFanType.MAX_FAN))
        return points * MISSING_TILE_FACTOR.pow(missing) * SHORT_FAN_FACTOR.pow(shortage)
    }

    /**
     * 計算混一色或清一色要換掉幾張牌。
     *
     * @param standing 立牌。
     * @param melds 副露。
     * @param allowsHonors 是否可以留字牌，混一色為 true，清一色為 false。
     * @return 最少要換掉的張數。副露已經不符合時為 null。
     */
    private fun missingForFlush(
        standing: List<Tile>,
        melds: List<Group>,
        allowsHonors: Boolean,
    ): Int? {
        if (!allowsHonors && melds.any { it.face !is Tile.Numeric }) return null
        val meldSuits = melds.mapNotNull { (it.face as? Tile.Numeric)?.suit }.distinct()
        if (meldSuits.size > 1) return null
        val suits = meldSuits.ifEmpty { Tile.Suit.entries }
        return suits.minOf { suit -> standing.count { if (it is Tile.Numeric) it.suit != suit else !allowsHonors } }
    }

    /**
     * 計算對對糊還缺幾張牌。
     *
     * @param counts 立牌中每種牌的張數。
     * @param melds 副露。
     * @return 四副刻子與一對眼還缺的張數。已經上過牌時為 null。
     */
    private fun missingForTriplets(counts: Map<Tile, Int>, melds: List<Group>): Int? {
        if (melds.any { it.isSequence }) return null
        val largest = counts.values.map { it.coerceAtMost(TRIPLET) }.sortedDescending()
        val needed = List((GROUPS - melds.size).coerceAtLeast(0)) { TRIPLET } + PAIR
        return needed.withIndex().sumOf { (index, size) -> size - largest.getOrElse(index) { 0 }.coerceAtMost(size) }
    }

    /**
     * 一副副露。
     *
     * @property face 其中一張牌的牌面，刻子與槓的每張牌都相同。
     * @property isSequence 是否為上牌。
     */
    private data class Group(val face: Tile, val isSequence: Boolean)

    /**
     * 手牌中的番子。
     *
     * @property ready 已成刻子或槓的番數。
     * @property pairs 只差一張就成刻子的對子各值幾番，由高到低排列。
     */
    private data class Honors(val ready: Int, val pairs: List<Int>) {
        /** 不計番子的情況。 */
        companion object {
            /** 沒有番子。 */
            val NONE = Honors(ready = 0, pairs = emptyList())
        }
    }

    /**
     * 一條做番的路線。
     *
     * @property fan 完成後不含番子的番數。
     * @property missing 完成牌型還要換掉或補進的張數。
     * @property honors 可以一起計算的番子。
     */
    private data class Route(
        val fan: Int,
        val missing: Int,
        val honors: Honors,
    )

    /** 估計用的固定值。 */
    private companion object {
        /** 刻子的張數。 */
        const val TRIPLET = 3

        /** 對子的張數。 */
        const val PAIR = 2

        /** 一副牌的組合數，不含眼。 */
        const val GROUPS = 4

        /** 每多缺一張牌的折扣。 */
        const val MISSING_TILE_FACTOR = 0.6

        /** 每少一番，要靠自摸等機會補足的折扣。 */
        const val SHORT_FAN_FACTOR = 0.4
    }
}
