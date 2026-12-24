package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandDecomposer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/**
 * 混全帶么九 (Chanta) 役種檢測器。
 *
 * 混全帶么九是立直麻將中的役種，條件如下：
 * - 門前清：2 翻
 * - 副露：1 翻
 *
 * 手牌的所有面子（順子、刻子、槓）和雀頭都必須包含老頭牌（1、9 數牌）或字牌。
 * 至少要有一個順子，並且至少有一張字牌，字牌可以只在雀頭：
 * - 沒有順子時是混老頭。
 * - 沒有字牌時是純全帶么九。
 *
 * @param handStructure 手牌結構（由 [RiichiHandDecomposer] 分割後的結果）。
 * @param isMenzen 是否為門前清（門前清則為 2 翻，否則為 1 翻）。
 * @return 混全帶么九役種結果，若不符合則返回 null。
 */
fun calculateRiichiChanta(
    handStructure: RiichiHandStructure,
    isMenzen: Boolean,
): RiichiYakuResult? {
    val standard = handStructure as? RiichiHandStructure.Standard ?: return null

    // 收集所有面子（手牌 + 副露）
    val allMentsus = standard.mentsus + standard.fuuro.map { it.mentsu }
    val groups = allMentsus.map { it.tiles } + listOf(listOf(standard.pair.tile))

    // 每個面子與雀頭都要包含老頭牌或字牌
    val allHaveTerminalOrHonor = groups.all { tiles -> tiles.any { it is Tile.Honor || (it is Tile.Numeric && it.isTerminal) } }
    if (!allHaveTerminalOrHonor) return null

    // 不包含任何字牌，是純全帶么九
    if (groups.none { tiles -> tiles.any { it is Tile.Honor } }) return null

    // 沒有順子，是混老頭
    if (allMentsus.none { it is RiichiMentsu.Shuntsu }) return null

    val han = if (isMenzen) 2 else 1
    return RiichiYakuResult.han(RiichiYakuType.Chanta, han)
}
