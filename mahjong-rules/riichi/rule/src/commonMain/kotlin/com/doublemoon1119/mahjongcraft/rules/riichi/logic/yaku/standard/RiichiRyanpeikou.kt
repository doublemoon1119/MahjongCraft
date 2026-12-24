package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandDecomposer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/**
 * 兩杯口 (Ryanpeikou) 役種檢測器。
 *
 * 手牌的四個順子可以分成兩組，每組是兩個相同的順子（例如兩個 123 萬和兩個 456 萬）。四個順子全部相同時也成立。
 *
 * - 必須為門前清（無副露），否則不能成立此役種。
 * - 與 [calculateRiichiIipeikou] 互斥，兩杯口優先於一杯口（3 翻 > 1 翻）。
 * - 同時也與七對子互斥，七對子優先於一杯口（2 翻 > 1 翻）。
 *
 * @param handStructure 手牌結構（由 [RiichiHandDecomposer] 分割後的結果）。
 * @param isMenzen 是否為門前清（無副露）。
 * @return 兩杯口役種結果，若不符合則返回 null。
 */
fun calculateRiichiRyanpeikou(
    handStructure: RiichiHandStructure,
    isMenzen: Boolean,
): RiichiYakuResult? {
    val standard = handStructure as? RiichiHandStructure.Standard ?: return null

    // 兩杯口必須為門前清
    if (!isMenzen) {
        return null
    }

    // 統計順子的數量
    val shuntsuCounts = standard.mentsus
        .mapNotNull { it as? RiichiMentsu.Shuntsu }
        .groupBy { it.headTile }
        .mapValues { it.value.size }

    // 每兩個相同的順子算一組，四個相同的順子算兩組
    val identicalPairs = shuntsuCounts.values.sumOf { it / 2 }

    return if (identicalPairs >= 2) {
        RiichiYakuResult.han(RiichiYakuType.Ryanpeikou, 3)
    } else {
        null
    }
}
