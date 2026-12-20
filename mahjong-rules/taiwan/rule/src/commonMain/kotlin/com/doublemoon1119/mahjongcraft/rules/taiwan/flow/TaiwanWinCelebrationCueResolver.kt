package com.doublemoon1119.mahjongcraft.rules.taiwan.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.scoring.TaiwanHandValueResult

/** 列出這次和牌成立的所有大牌台種的台灣麻將解析器，依 [TaiwanWinCelebrationCueIds] 的優先序排列。 */
object TaiwanWinCelebrationCueResolver : WinCelebrationCueResolver {
    override fun resolve(result: HandValueResult): List<String> {
        val taiwan = result as? TaiwanHandValueResult ?: return emptyList()
        val types = taiwan.taiResults.map { it.type }.toSet()
        return TaiwanWinCelebrationCueIds.bigHandTypes.filter { it in types }.map(TaiwanWinCelebrationCueIds::bigHand)
    }
}
