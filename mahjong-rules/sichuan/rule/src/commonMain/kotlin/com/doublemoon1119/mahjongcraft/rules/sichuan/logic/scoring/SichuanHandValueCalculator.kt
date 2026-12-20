package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandDecomposer
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandDecomposition
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus

/**
 * 四川麻將的計番。
 *
 * - 手上或副露有定缺花色的牌時不能和。
 * - 牌型項目在所有拆法與七對中取番數最高的一項，再加上根與加番項目。
 * - 天胡、地胡在設定開啟時直接以封頂計。
 * - 超過封頂時以封頂計；未達最低番數時不成和。
 *
 * @property config 規則設定。
 */
class SichuanHandValueCalculator(private val config: SichuanRuleConfig) : HandValueCalculator<SichuanHandValueContext, SichuanHandValueResult> {
    override fun calculate(context: SichuanHandValueContext): SichuanHandValueResult {
        val standing = context.hand.standingTiles.map { it.tile }
        val meldTiles = context.hand.melds.flatMap { meld -> meld.tiles.map { it.tile } }
        val allTiles = standing + meldTiles + context.winningTile
        if (allTiles.any { it !is Tile.Numeric }) return SichuanHandValueResult.NOT_WINNING
        if (context.voidSuit != null && allTiles.any { (it as Tile.Numeric).suit == context.voidSuit }) return SichuanHandValueResult.NOT_WINNING
        val pattern = bestPattern(context, standing) ?: return SichuanHandValueResult.NOT_WINNING
        val additions = additions(context, allTiles, pattern)
        val fans = listOf(SichuanFanResult(pattern.type)) + additions
        val opening = context.situation.openingWin?.takeIf { config.heavenlyAndEarthlyWins }
        val cap = config.scoreConfig.fanCap
        val rawFan = if (opening != null) cap else fans.sumOf { it.type.fan * it.count }
        val totalFan = minOf(rawFan, cap)
        if (totalFan < config.minimumWinConstraint) return SichuanHandValueResult.NOT_WINNING
        return SichuanHandValueResult(
            isWinningHand = true,
            fans = fans + listOfNotNull(opening?.let(::SichuanFanResult)),
            rawFan = rawFan,
            totalFan = totalFan,
        )
    }

    /**
     * 在七對與所有標準拆法中找出番數最高的牌型。
     *
     * @param context 計番情境。
     * @param standing 不含和牌張的立牌。
     * @return 最高的牌型與它是否只能單吊成將。牌形不完整時為 null。
     */
    private fun bestPattern(context: SichuanHandValueContext, standing: List<Tile>): Pattern? {
        val candidates = mutableListOf<Pattern>()
        sevenPairsPattern(context, standing)?.let(candidates::add)
        val decompositions = StandardHandDecomposer.decompose(
            handTiles = standing,
            winningTile = context.winningTile,
            exposedMeldCount = context.hand.melds.size,
            targetMelds = STANDARD_TARGET_MELDS,
        )
        val singleWait = decompositions.isNotEmpty() && decompositions.all { it.winningGroupIndex == null }
        decompositions.forEach { candidates += Pattern(standardPattern(context, it), singleWait) }
        return candidates.maxByOrNull { it.type.fan }
    }

    /**
     * 七對的牌型。設定不承認七對、有副露或不是七組對子時為 null。
     *
     * @param context 計番情境。
     * @param standing 不含和牌張的立牌。
     * @return 七對或清七對。
     */
    private fun sevenPairsPattern(context: SichuanHandValueContext, standing: List<Tile>): Pattern? {
        if (!config.sevenPairs || context.hand.melds.isNotEmpty()) return null
        val tiles = standing + context.winningTile
        if (tiles.size != SEVEN_PAIRS_TILES || tiles.groupingBy { it }.eachCount().values.any { it % 2 != 0 }) return null
        val type = if (isSingleSuit(tiles)) SichuanFanType.FULL_FLUSH_SEVEN_PAIRS else SichuanFanType.SEVEN_PAIRS
        return Pattern(type, singleWait = true)
    }

    /**
     * 一種標準拆法的最高牌型。
     *
     * @param context 計番情境。
     * @param decomposition 立牌與和牌張的拆法，副露另外計入。
     * @return 牌型項目。
     */
    private fun standardPattern(context: SichuanHandValueContext, decomposition: StandardHandDecomposition): SichuanFanType {
        val melds = context.hand.melds
        val allPungs = decomposition.groups.all { it is StandardHandGroup.Triplet } && melds.none { it.type == MeldType.Chi }
        val sets: List<List<Tile>> = decomposition.groups.map { it.tiles } + melds.map { meld -> meld.tiles.map { it.tile } }
        val tiles = sets.flatten() + decomposition.pair
        val fullFlush = isSingleSuit(tiles)
        val terminals = (sets + listOf(listOf(decomposition.pair))).all { set -> set.any { (it as Tile.Numeric).value in TERMINALS } }
        val twoFiveEight = allPungs && tiles.all { (it as Tile.Numeric).value in TWO_FIVE_EIGHT }
        return when {
            fullFlush && allPungs -> SichuanFanType.FULL_FLUSH_ALL_PUNGS
            twoFiveEight -> SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS
            fullFlush -> SichuanFanType.FULL_FLUSH
            terminals -> SichuanFanType.TERMINALS_IN_ALL_SETS
            allPungs -> SichuanFanType.ALL_PUNGS
            else -> SichuanFanType.PLAIN
        }
    }

    /**
     * 根與加番項目。
     *
     * @param context 計番情境。
     * @param allTiles 整手牌，含副露與和牌張。
     * @param pattern 選定的牌型。
     * @return 成立的加番項目。
     */
    private fun additions(context: SichuanHandValueContext, allTiles: List<Tile>, pattern: Pattern): List<SichuanFanResult> {
        val situation = context.situation
        val roots = allTiles.groupingBy { it }.eachCount().values.count { it == COPIES_PER_TILE }
        return listOfNotNull(
            if (roots > 0) SichuanFanResult(SichuanFanType.ROOT, roots) else null,
            SichuanFanResult(SichuanFanType.WIN_AFTER_KAN).takeIf { situation.isWinAfterKan },
            SichuanFanResult(SichuanFanType.WIN_ON_KAN_DISCARD).takeIf { situation.isWinOnKanDiscard },
            SichuanFanResult(SichuanFanType.ROBBING_KAN).takeIf { situation.isRobbingKan },
            SichuanFanResult(SichuanFanType.LAST_TILE).takeIf { situation.isLastTile },
            SichuanFanResult(SichuanFanType.SINGLE_WAIT_ON_LAST_TILE).takeIf { situation.isLastTile && pattern.singleWait },
            SichuanFanResult(SichuanFanType.SELF_DRAW).takeIf { context.isTsumo && config.scoreConfig.selfDrawBonus == SichuanSelfDrawBonus.ADD_FAN },
        )
    }

    /**
     * 判斷牌是否全是同一種花色。
     *
     * @param tiles 數牌。
     * @return 只有一種花色時為 true。
     */
    private fun isSingleSuit(tiles: List<Tile>): Boolean = tiles.map { (it as Tile.Numeric).suit }.distinct().size == 1

    /**
     * 一手牌選定的牌型。
     *
     * @property type 牌型項目。
     * @property singleWait 和牌張是否只能當將。
     */
    private data class Pattern(val type: SichuanFanType, val singleWait: Boolean)

    private companion object {
        /** 和牌所需的面子數。 */
        const val STANDARD_TARGET_MELDS = 4

        /** 七對的張數。 */
        const val SEVEN_PAIRS_TILES = 14

        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4

        /** 么九牌的點數。 */
        val TERMINALS: Set<Int> = setOf(1, 9)

        /** 將對使用的點數。 */
        val TWO_FIVE_EIGHT: Set<Int> = setOf(2, 5, 8)
    }
}
