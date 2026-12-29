package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.WinDetailAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds

/** 依食糊結算的番種及終局事實判定香港麻將專屬成果。 */
internal class HongKongGameAchievementResolver :
    GameAchievementResolver by WinDetailAchievementResolver(
        ruleModuleId = HongKongRuleModuleIds.HONG_KONG,
        matchCompletedAchievementId = HongKongAchievementIds.MATCH_COMPLETED,
        entryFieldId = HongKongWinSettlementIds.FAN_FIELD,
        achievementsForEntries = { ids -> ids.mapNotNull(HongKongWinSettlementIds::fanType).mapNotNullTo(linkedSetOf(), HongKongAchievementIds::forFan) },
    )
