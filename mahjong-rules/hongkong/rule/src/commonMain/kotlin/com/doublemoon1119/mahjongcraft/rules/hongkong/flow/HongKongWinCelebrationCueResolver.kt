package com.doublemoon1119.mahjongcraft.rules.hongkong.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult

/** 列出這次食糊成立的所有例牌的香港麻將解析器，依 [HongKongWinCelebrationCueIds] 的優先序排列。 */
object HongKongWinCelebrationCueResolver : WinCelebrationCueResolver {
    override fun resolve(result: HandValueResult): List<String> = (result as? HongKongHandValueResult)?.let(HongKongWinCelebrationCueIds::cuesOf).orEmpty()
}
