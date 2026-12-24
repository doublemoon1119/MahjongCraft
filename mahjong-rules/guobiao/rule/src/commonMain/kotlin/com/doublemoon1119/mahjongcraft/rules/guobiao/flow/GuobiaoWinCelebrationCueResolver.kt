package com.doublemoon1119.mahjongcraft.rules.guobiao.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueResult

/** 列出這次和牌成立的所有大牌番種的國標麻將解析器，依 [GuobiaoWinCelebrationCueIds] 的優先序排列。 */
object GuobiaoWinCelebrationCueResolver : WinCelebrationCueResolver {
    override fun resolve(result: HandValueResult): List<String> {
        val guobiao = result as? GuobiaoHandValueResult ?: return emptyList()
        val types = guobiao.fanResults.map { it.type }.toSet()
        return GuobiaoWinCelebrationCueIds.bigHandTypes.filter { it in types }.map(GuobiaoWinCelebrationCueIds::bigHand)
    }
}
