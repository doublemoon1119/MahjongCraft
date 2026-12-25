package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchCompletion
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettlementKind
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import kotlin.uuid.Uuid

/** 依食糊結算的番種及終局事實判定香港麻將專屬成果。 */
internal class HongKongGameAchievementResolver : GameAchievementResolver {
    override val ruleModuleId: String = HongKongRuleModuleIds.HONG_KONG

    override fun resolve(batch: CommittedMatchEventBatch): Map<Uuid, Set<String>> {
        val achievements = mutableMapOf<Uuid, MutableSet<String>>()
        fun add(playerId: Uuid, id: String) {
            achievements.getOrPut(playerId) { linkedSetOf() }.add(id)
        }

        batch.events.forEach { event ->
            when (event) {
                is MatchEndedEvent -> if (event.completion == MatchCompletion.COMPLETED) {
                    event.completedPlayerIds.forEach { add(it, HongKongAchievementIds.MATCH_COMPLETED) }
                }

                is RoundSettledEvent -> if (event.kind == RoundSettlementKind.WIN) {
                    event.winGroups.filter { it.source == WinGroupSource.WIN_SETTLEMENT }.forEach { group ->
                        group.winners.forEach { winner ->
                            winner.detailFields.filter { it.id == HongKongWinSettlementIds.FAN_FIELD }
                                .flatMap { it.entries }
                                .mapNotNull { HongKongWinSettlementIds.fanType(it.id) }
                                .mapNotNull(HongKongAchievementIds::forFan)
                                .forEach { add(winner.playerId, it) }
                        }
                    }
                }

                else -> Unit
            }
        }
        return achievements
    }
}
