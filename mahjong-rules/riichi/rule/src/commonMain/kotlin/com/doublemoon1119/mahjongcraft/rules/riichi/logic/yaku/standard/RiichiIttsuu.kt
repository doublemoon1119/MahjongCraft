package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandDecomposer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/** 一氣通貫三個順子各自的最小數字，依序是 123、456、789。 */
private val ITTSUU_HEAD_VALUES = setOf(1, 4, 7)

/**
 * 一氣通貫 (Ittsuu) 役種檢測器。
 *
 * 萬、筒、條三種花色中，某種花色同時擁有 123、456、789 三個順子。
 * 門前清時為 2 番，副露時為 1 番。
 *
 * 順子可以來自手牌或副露。只是九種數字都有，但沒有拆成這三個順子時不成立。
 *
 * @param handStructure 手牌結構（由 [RiichiHandDecomposer] 分割後的結果）。
 * @param isMenzen 是否為門前清（無副露）。
 * @return 一氣通貫役種結果，若不符合則返回 null。
 */
fun calculateRiichiIttsuu(
    handStructure: RiichiHandStructure,
    isMenzen: Boolean,
): RiichiYakuResult? {
    val standard = handStructure as? RiichiHandStructure.Standard ?: return null

    // 收集所有面子（手牌 + 副露）
    val allMentsus = standard.mentsus + standard.fuuro.map { it.mentsu }

    // 每種花色的順子從哪些數字開始
    val headValuesBySuit = allMentsus
        .mapNotNull { (it as? RiichiMentsu.Shuntsu)?.headTile as? Tile.Numeric }
        .groupBy({ it.suit }, { it.value })
    if (headValuesBySuit.values.none { it.containsAll(ITTSUU_HEAD_VALUES) }) return null

    val han = if (isMenzen) 2 else 1
    return RiichiYakuResult.han(RiichiYakuType.Ittsuu, han)
}
