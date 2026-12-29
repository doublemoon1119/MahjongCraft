package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.WinDetailAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds

/** 依胡牌結算的台種（包含花胡）及終局事實判定台灣麻將專屬成果。 */
internal class TaiwanGameAchievementResolver :
    GameAchievementResolver by WinDetailAchievementResolver(
        ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
        matchCompletedAchievementId = TaiwanAchievementIds.MATCH_COMPLETED,
        entryFieldId = TaiwanWinSettlementIds.TAI_FIELD,
        achievementsForEntries = { ids -> ids.mapNotNull(TaiwanWinSettlementIds::taiType).mapNotNullTo(linkedSetOf(), TaiwanAchievementIds::forTai) },
    )
