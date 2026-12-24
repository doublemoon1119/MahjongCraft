package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 列出順子之間的番種可以怎麼計。
 *
 * 一般高、喜相逢、連六、老少副的計法：
 *
 * - 有四副順子組成的番種時不計。
 * - 有三副順子組成的番種時，只有剩下的那副順子可以再和其中一副計一次。
 * - 都沒有時，每副新的順子只能和已經計過的順子套算一次，同一副順子也不能重複計相同番種。
 *
 * @param starts 各副順子最小的牌。
 * @param pair 雀頭的牌面。
 * @return 每種計法成立的番種，重複成立時重複列出。沒有番種時為一個空清單。
 */
internal fun sequenceFanOptions(starts: List<Tile.Numeric>, pair: Tile): List<List<GuobiaoFanType>> {
    val fourSequenceFans = if (starts.size == 4) fourSequenceFans(starts, pair).map(::listOf) else emptyList()
    val threeSequenceFans = starts.indices.toList().combinationsOfThree().flatMap { indices ->
        val used = indices.map(starts::get)
        val remaining = starts.filterIndexed { index, _ -> index !in indices }
        val extras = remaining.flatMap { start -> used.mapNotNull { twoSequenceFan(it, start) } }.distinct()
        threeSequenceFans(used).flatMap { fan ->
            if (extras.isEmpty()) listOf(listOf(fan)) else extras.map { listOf(fan, it) }
        }
    }
    return (fourSequenceFans + threeSequenceFans).ifEmpty { twoSequenceFanOptions(starts) }
}

/**
 * 判斷四副順子組成的番種。
 *
 * @param starts 四副順子最小的牌。
 * @param pair 雀頭的牌面。
 * @return 成立的番種。
 */
private fun fourSequenceFans(starts: List<Tile.Numeric>, pair: Tile): List<GuobiaoFanType> {
    val values = starts.map { it.value }.sorted()
    val suits = starts.map { it.suit }.toSet()
    val hasTerminalChows = pair is Tile.Numeric && pair.value == 5 && values == listOf(1, 1, 7, 7)
    return buildList {
        if (suits.size == 1) {
            if (hasTerminalChows && pair.suit in suits) add(GuobiaoFanType.PureTerminalChows)
            if (values.toSet().size == 1) add(GuobiaoFanType.QuadrupleChow)
            if (values.isShiftedBy(1) || values.isShiftedBy(2)) add(GuobiaoFanType.FourPureShiftedChows)
        }
        if (hasTerminalChows && suits.size == 2 && pair.suit !in suits && starts.toSet().size == 4) {
            add(GuobiaoFanType.ThreeSuitedTerminalChows)
        }
    }
}

/**
 * 判斷三副順子組成的番種。
 *
 * @param starts 三副順子最小的牌。
 * @return 成立的番種。
 */
private fun threeSequenceFans(starts: List<Tile.Numeric>): List<GuobiaoFanType> {
    val values = starts.map { it.value }.sorted()
    return buildList {
        when (starts.map { it.suit }.toSet().size) {
            1 -> {
                if (values.toSet().size == 1) add(GuobiaoFanType.PureTripleChow)
                if (values.isShiftedBy(3)) add(GuobiaoFanType.PureStraight)
                if (values.isShiftedBy(1) || values.isShiftedBy(2)) add(GuobiaoFanType.PureShiftedChows)
            }
            3 -> {
                if (values.toSet().size == 1) add(GuobiaoFanType.MixedTripleChow)
                if (values.isShiftedBy(3)) add(GuobiaoFanType.MixedStraight)
                if (values.isShiftedBy(1)) add(GuobiaoFanType.MixedShiftedChows)
            }
        }
    }
}

/**
 * 判斷兩副順子組成的番種。兩副順子最多成立一種。
 *
 * @param first 第一副順子最小的牌。
 * @param second 第二副順子最小的牌。
 * @return 成立的番種。沒有時為 null。
 */
private fun twoSequenceFan(first: Tile.Numeric, second: Tile.Numeric): GuobiaoFanType? {
    val values = listOf(first.value, second.value).sorted()
    return when {
        first == second -> GuobiaoFanType.PureDoubleChow
        values[0] == values[1] -> GuobiaoFanType.MixedDoubleChow
        first.suit != second.suit -> null
        values[1] - values[0] == 3 -> GuobiaoFanType.ShortStraight
        values == listOf(1, 7) -> GuobiaoFanType.TwoTerminalChows
        else -> null
    }
}

/**
 * 沒有三副以上的順子番種時，列出一般高、喜相逢、連六、老少副番數最多的計法。
 *
 * @param starts 各副順子最小的牌。
 * @return 番數最多的全部計法。沒有番種時為一個空清單。
 */
private fun twoSequenceFanOptions(starts: List<Tile.Numeric>): List<List<GuobiaoFanType>> {
    val links = starts.indices.flatMap { first ->
        (first + 1..starts.lastIndex).mapNotNull { second ->
            twoSequenceFan(starts[first], starts[second])?.let { SequenceLink(first, second, it) }
        }
    }
    val options = links.fold(listOf(emptyList<SequenceLink>())) { chosen, link ->
        chosen + chosen.filter { canAdd(it, link) }.map { it + link }
    }
    val most = options.maxOf { it.size }
    return options.filter { it.size == most }.map { option -> option.map { it.fan }.sorted() }.distinct()
}

/**
 * 判斷能否再計一個兩副順子的番種。
 *
 * @param chosen 已經計入的番種。
 * @param link 要加入的番種。
 * @return 兩副順子還沒有直接或間接套算在一起，且都沒計過相同番種時為 true。
 */
private fun canAdd(chosen: List<SequenceLink>, link: SequenceLink): Boolean {
    if (chosen.any { it.fan == link.fan && (link.first in it || link.second in it) }) return false
    val connected = mutableSetOf(link.first)
    do {
        val added = chosen.any { (it.first in connected) != (it.second in connected) && connected.addAll(listOf(it.first, it.second)) }
    } while (added)
    return link.second !in connected
}

/**
 * 兩副順子之間成立的番種。
 *
 * @property first 第一副順子的位置。
 * @property second 第二副順子的位置。
 * @property fan 成立的番種。
 */
private data class SequenceLink(
    val first: Int,
    val second: Int,
    val fan: GuobiaoFanType,
) {
    /**
     * 判斷某副順子是否用在這個番種。
     *
     * @param index 順子的位置。
     * @return 有使用時為 true。
     */
    operator fun contains(index: Int): Boolean = index == first || index == second
}
