package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.WinDetailAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds

/**
 * 依胡牌結算的番種及終局事實判定四川麻將專屬成果。
 *
 * 和牌後本局繼續時每次和牌也各有一次結算，所以血戰中先後胡牌的玩家各自判定。
 */
internal class SichuanAchievementResolver :
    GameAchievementResolver by WinDetailAchievementResolver(
        ruleModuleId = SichuanRuleModuleIds.SICHUAN,
        matchCompletedAchievementId = SichuanAchievementIds.MATCH_COMPLETED,
        entryFieldId = SichuanWinSettlementIds.FAN_FIELD,
        achievementsForEntries = { ids -> SichuanAchievementIds.forFans(ids.mapNotNullTo(mutableSetOf(), SichuanWinSettlementIds::fanType)) },
    )
