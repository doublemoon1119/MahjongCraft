package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.WinDetailAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds

/** 依和牌結算的番種及終局事實判定國標麻將專屬成果。 */
internal class GuobiaoGameAchievementResolver :
    GameAchievementResolver by WinDetailAchievementResolver(
        ruleModuleId = GuobiaoRuleModuleIds.GUOBIAO,
        matchCompletedAchievementId = GuobiaoAchievementIds.MATCH_COMPLETED,
        entryFieldId = GuobiaoWinSettlementIds.FAN_FIELD,
        achievementsForEntries = { ids -> ids.mapNotNull(GuobiaoWinSettlementIds::fanType).mapNotNullTo(linkedSetOf(), GuobiaoAchievementIds::forFan) },
    )
