package com.doublemoon1119.mahjongcraft.rules.sichuan.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueResult

/** 列出這次和牌成立的所有大牌番種的四川麻將解析器，依 [SichuanWinCelebrationCueIds] 的優先序排列。 */
object SichuanWinCelebrationCueResolver : WinCelebrationCueResolver {
    override fun resolve(result: HandValueResult): List<String> {
        val sichuan = result as? SichuanHandValueResult ?: return emptyList()
        val types = sichuan.fans.map { it.type }.toSet()
        return SichuanWinCelebrationCueIds.bigHandTypes.filter { it in types }.map(SichuanWinCelebrationCueIds::bigHand)
    }
}
