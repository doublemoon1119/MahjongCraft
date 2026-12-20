package com.doublemoon1119.mahjongcraft.rules.sichuan.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiHandler
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.toOwnHand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.accepts
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import kotlin.uuid.Uuid

/**
 * 四川麻將的 AI 換三張與定缺，只看自己的手牌。
 *
 * 評估一手牌時，假設之後會定缺最不需要的那一門，只用其餘兩門估計：
 * - 先比向聽數，越少越好；
 * - 向聽數相同時比有效牌，也就是摸到後能減少向聽數的牌還剩幾張，越多越好。
 *
 * 換三張從可以一起換出的同一門裡，挑拿掉後評估最好的三張；評估相同時換張數較少的那一門。
 * 定缺挑拿掉那一門後評估最好的花色；評估相同時選張數較少的那一門。其他選擇步驟交給 AI 的預設提交。
 */
object SichuanRuleDecisionAi : RuleDecisionAiHandler {
    override fun decide(context: RuleDecisionAiContext, module: MahjongRuleModule<*>): RuleDecisionSubmission? {
        val self = context.snapshot.players.first { it.id == context.selfId }
        val tiles = self.hand.toOwnHand(module.createTileInterpretationPolicy()).tiles
        val evaluator = Evaluator(module.createShantenCalculator())
        val submission = when (context.stepId) {
            SichuanRuleDecisionResolver.EXCHANGE_STEP -> (context.inputSpec as? RuleDecisionInputSpec.TileSelection)?.let { exchange(it, tiles, evaluator) }
            SichuanRuleDecisionResolver.VOID_SUIT_STEP -> voidSuit(tiles, evaluator)
            else -> null
        }
        return submission?.takeIf { context.inputSpec.accepts(it) }
    }

    /**
     * 挑出拿掉後評估最好的三張。
     *
     * @param spec 換三張的輸入規格，決定哪些牌可以一起換出。
     * @param tiles 自己的立牌。
     * @param evaluator 手牌評估。
     * @return 要換出的牌。沒有任何一門夠張數時為 null。
     */
    private fun exchange(spec: RuleDecisionInputSpec.TileSelection, tiles: List<IdentifiedTile>, evaluator: Evaluator): RuleDecisionSubmission? {
        val eligible = tiles.filter { it.id in spec.eligibleTileIds }.sortedWith(TILE_ORDER)
        val groups = eligible.groupBy { spec.groupByTileId[it.id] }.values.filter { it.size >= spec.minCount }
        val best = groups.flatMap { group -> combinations(group, spec.minCount).map { group to it } }
            .distinctBy { (_, picked) -> picked.map(IdentifiedTile::tile) }
            .minWithOrNull(
                comparator = compareBy<Pair<List<IdentifiedTile>, List<IdentifiedTile>>> { (_, picked) ->
                    val pickedIds = picked.mapTo(mutableSetOf()) { it.id }
                    evaluator.bestOutlook(tiles.filter { it.id !in pickedIds })
                }.thenBy { (group, _) -> group.size },
            ) ?: return null
        return RuleDecisionSubmission.Tiles(best.second.mapTo(linkedSetOf()) { it.id })
    }

    /**
     * 挑出拿掉後評估最好的花色。
     *
     * @param tiles 自己的立牌。
     * @param evaluator 手牌評估。
     * @return 定缺的選擇。
     */
    private fun voidSuit(tiles: List<IdentifiedTile>, evaluator: Evaluator): RuleDecisionSubmission {
        val suit = Tile.Suit.entries.minWith(
            comparator = compareBy<Tile.Suit> { evaluator.outlook(tiles, it) }.thenBy { suit -> tiles.count { suitOf(it) == suit } },
        )
        return RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(suit))
    }

    /**
     * 從 [tiles] 依序取出 [count] 張的所有組合。
     *
     * @param tiles 候選的牌，已排序。
     * @param count 每組的張數。
     * @return 所有組合，依候選順序排列。
     */
    private fun combinations(tiles: List<IdentifiedTile>, count: Int): List<List<IdentifiedTile>> {
        if (count == 0) return listOf(emptyList())
        return tiles.indices.flatMap { index ->
            combinations(tiles.subList(index + 1, tiles.size), count - 1).map { listOf(tiles[index]) + it }
        }
    }

    /**
     * 取得數牌的花色。四川麻將只有數牌。
     *
     * @param tile 牌張。
     * @return 花色。
     */
    private fun suitOf(tile: IdentifiedTile): Tile.Suit? = (tile.tile as? Tile.Numeric)?.suit

    /**
     * 一手牌的評估：向聽數越少越好，相同時有效牌越多越好。
     *
     * @property shanten 向聽數。和牌時為 -1。
     * @property usefulTiles 有效牌剩下的張數。
     */
    private data class Outlook(val shanten: Int, val usefulTiles: Int) : Comparable<Outlook> {
        override fun compareTo(other: Outlook): Int = compareValuesBy(this, other, { it.shanten }, { -it.usefulTiles })
    }

    /**
     * 用規則的向聽計算評估手牌。
     *
     * @property calculator 規則的向聽計算。
     */
    private class Evaluator(private val calculator: ShantenCalculator) {
        /**
         * 假設定缺最不需要的那一門時，[tiles] 的評估。
         *
         * @param tiles 手牌。
         * @return 三種定缺裡最好的評估。
         */
        fun bestOutlook(tiles: List<IdentifiedTile>): Outlook = Tile.Suit.entries.minOf { outlook(tiles, it) }

        /**
         * 定缺 [voidSuit] 時 [tiles] 的評估：那一門的牌不算，有效牌也只算其餘兩門。
         *
         * @param tiles 手牌。
         * @param voidSuit 假設定缺的花色。
         * @return 評估。
         */
        fun outlook(tiles: List<IdentifiedTile>, voidSuit: Tile.Suit): Outlook {
            val kept = tiles.filter { (it.tile as? Tile.Numeric)?.suit != voidSuit }
            val shanten = shantenOf(kept)
            val owned = tiles.groupingBy { it.tile }.eachCount()
            val useful = Tile.Suit.entries.filter { it != voidSuit }.sumOf { suit ->
                (1..NUMBERS).sumOf { number ->
                    val tile = Tile.Numeric(suit, number)
                    val left = COPIES_PER_TILE - (owned[tile] ?: 0)
                    if (left > 0 && shantenOf(kept + IdentifiedTile(PROBE_ID, tile)) < shanten) left else 0
                }
            }
            return Outlook(shanten = shanten, usefulTiles = useful)
        }

        /**
         * [tiles] 的向聽數。
         *
         * @param tiles 立牌。
         * @return 向聽數。和牌時為 -1。
         */
        private fun shantenOf(tiles: List<IdentifiedTile>): Int = when (val result = calculator.calculate(Hand(tiles = tiles))) {
            ShantenResult.Complete -> -1
            is ShantenResult.Tenpai -> 0
            is ShantenResult.NotTenpai -> result.shanten
        }
    }

    /** 牌的排列順序：花色，再點數，再識別碼，讓相同手牌得到相同選擇。 */
    private val TILE_ORDER: Comparator<IdentifiedTile> = compareBy<IdentifiedTile>({ (it.tile as? Tile.Numeric)?.suit }, { (it.tile as? Tile.Numeric)?.value }, { it.id.toString() })

    /** 每種牌的張數。 */
    private const val COPIES_PER_TILE = 4

    /** 每一門的點數種類。 */
    private const val NUMBERS = 9

    /** 試摸一張牌時使用的識別碼。 */
    private val PROBE_ID: Uuid = Uuid.NIL
}
