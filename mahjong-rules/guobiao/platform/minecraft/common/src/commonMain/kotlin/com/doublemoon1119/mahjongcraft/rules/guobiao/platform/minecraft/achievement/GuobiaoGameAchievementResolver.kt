package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchCompletion
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettlementKind
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import kotlin.uuid.Uuid

/** 依和牌結算的番種及終局事實判定國標麻將專屬成果。 */
internal class GuobiaoGameAchievementResolver : GameAchievementResolver {
    override val ruleModuleId: String = GuobiaoRuleModuleIds.GUOBIAO

    override fun resolve(batch: CommittedMatchEventBatch): Map<Uuid, Set<String>> {
        val achievements = mutableMapOf<Uuid, MutableSet<String>>()
        fun add(playerId: Uuid, id: String) {
            achievements.getOrPut(playerId) { linkedSetOf() }.add(id)
        }

        batch.events.forEach { event ->
            when (event) {
                is MatchEndedEvent -> if (event.completion == MatchCompletion.COMPLETED) {
                    event.completedPlayerIds.forEach { add(it, GuobiaoAchievementIds.MATCH_COMPLETED) }
                }

                is RoundSettledEvent -> if (event.kind == RoundSettlementKind.WIN) {
                    event.winGroups.filter { it.source == WinGroupSource.WIN_SETTLEMENT }.forEach { group ->
                        group.winners.forEach { winner ->
                            winner.detailFields.filter { it.id == GuobiaoWinSettlementIds.FAN_FIELD }
                                .flatMap { it.entries }
                                .mapNotNull { GuobiaoWinSettlementIds.fanType(it.id) }
                                .mapNotNull(GuobiaoAchievementIds::forFan)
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
