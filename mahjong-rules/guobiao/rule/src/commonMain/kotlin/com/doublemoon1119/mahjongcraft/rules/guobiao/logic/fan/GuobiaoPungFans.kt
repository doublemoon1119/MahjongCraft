package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 列出數牌刻子之間的番種可以怎麼計。
 *
 * 有三副刻子組成的番種時，只有剩下的那副刻子可以再和其中一副計一次雙同刻。
 *
 * @param pungs 數牌刻子的牌面，槓也算在內。
 * @return 每種計法成立的番種，重複成立時重複列出。沒有番種時為一個空清單。
 */
internal fun pungFanOptions(pungs: List<Tile.Numeric>): List<List<GuobiaoFanType>> {
    if (pungs.size == 4 && pungs.map { it.suit }.toSet().size == 1 && pungs.map { it.value }.sorted().isShiftedBy(1)) {
        return listOf(listOf(GuobiaoFanType.FourPureShiftedPungs))
    }
    val threePungOptions = pungs.combinationsOfThree().flatMap { used ->
        val hasDoublePung = (pungs - used.toSet()).any { rest -> used.any { it.value == rest.value } }
        threePungFans(used).map { fan -> if (hasDoublePung) listOf(fan, GuobiaoFanType.DoublePung) else listOf(fan) }
    }
    return threePungOptions.ifEmpty {
        listOf(pungs.groupBy { it.value }.values.filter { it.size == 2 }.map { GuobiaoFanType.DoublePung })
    }
}

/**
 * 判斷三副數牌刻子組成的番種。
 *
 * @param pungs 三副刻子的牌面。
 * @return 成立的番種。
 */
private fun threePungFans(pungs: List<Tile.Numeric>): List<GuobiaoFanType> {
    val values = pungs.map { it.value }.sorted()
    val suitCount = pungs.map { it.suit }.toSet().size
    return buildList {
        if (suitCount == 1 && values.isShiftedBy(1)) add(GuobiaoFanType.PureShiftedPungs)
        if (suitCount == 3 && values.isShiftedBy(1)) add(GuobiaoFanType.MixedShiftedPungs)
        if (suitCount == 3 && values.toSet().size == 1) add(GuobiaoFanType.TriplePung)
    }
}
