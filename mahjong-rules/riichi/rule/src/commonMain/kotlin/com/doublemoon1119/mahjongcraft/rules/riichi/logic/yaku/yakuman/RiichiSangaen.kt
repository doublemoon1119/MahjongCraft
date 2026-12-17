package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.yakuman

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandDecomposer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/**
 * 小三元與大三元役滿檢測器。
 *
 * 三元系列役種要求手牌包含中、發、白三種三元牌的刻子（面子）。
 *
 * ## 小三元 (Shousangen) - 2 番
 * - 包含中、發、白三種三元牌中的兩種刻子
 * - 剩餘一組三元牌為雀頭
 *
 * 牌型結構（14 張）：
 * - 三元牌刻子 × 2（2 × 3 = 6 張）
 * - 三元牌雀頭（2 張）
 * - 任意面子 × 2（6 張）
 *
 * ## 大三元 (Daisangen) - 役滿
 * - 包含中、發、白三種三元牌的全部刻子
 * - 剩餘任意兩張牌形成雀頭
 *
 * 牌型結構（14 張）：
 * - 三元牌刻子 × 3（3 × 3 = 9 張）
 * - 任意面子 × 1（3 張）
 * - 任意雀頭（2 張）
 *
 * @param handStructure 手牌結構（由 [RiichiHandDecomposer] 分割後的結果）。
 * @return 小三元或大三元結果，若不符合則返回 null。
 */
fun calculateRiichiSangaen(
    handStructure: RiichiHandStructure,
): RiichiYakuResult? {
    val standard = handStructure as? RiichiHandStructure.Standard ?: return null

    // 所有三元牌
    val dragonTiles = listOf(
        Tile.Honor.Red,
        Tile.Honor.Green,
        Tile.Honor.White,
    )

    // 收集所有面子（手牌 + 副露）
    val allMentsus = standard.mentsus + standard.fuuro.map { it.mentsu }

    // 計算所有三元牌的刻子
    val dragonKotsuCount = allMentsus.count { mentsu ->
        (
            mentsu is RiichiMentsu.Kotsu ||
                mentsu is RiichiMentsu.Ankan ||
                mentsu is RiichiMentsu.Minkan ||
                mentsu is RiichiMentsu.Kakan
            ) &&
            mentsu.tiles.all { it in dragonTiles }
    }

    // 三個三元牌刻子，必為大三元（役滿）
    if (dragonKotsuCount == 3) {
        return RiichiYakuResult.yakuman(RiichiYakuType.Daisangen)
    }

    // 兩個三元牌刻子，且雀頭為三元牌是為小三元（2 番）
    if (dragonKotsuCount == 2 && standard.pair.tile in dragonTiles) {
        return RiichiYakuResult.han(RiichiYakuType.Shousangen, 2)
    }

    return null
}
