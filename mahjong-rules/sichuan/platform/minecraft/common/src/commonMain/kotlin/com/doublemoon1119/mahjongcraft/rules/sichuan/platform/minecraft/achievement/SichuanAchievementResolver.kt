package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchCompletion
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettlementKind
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import kotlin.uuid.Uuid

/**
 * 依胡牌結算的番種及終局事實判定四川麻將專屬成果。
 *
 * 和牌後本局繼續時每次和牌也各有一次結算，所以血戰中先後胡牌的玩家各自判定。
 */
internal class SichuanAchievementResolver : GameAchievementResolver {
    override val ruleModuleId: String = SichuanRuleModuleIds.SICHUAN

    override fun resolve(batch: CommittedMatchEventBatch): Map<Uuid, Set<String>> {
        val achievements = mutableMapOf<Uuid, MutableSet<String>>()
        fun add(playerId: Uuid, ids: Collection<String>) {
            if (ids.isNotEmpty()) achievements.getOrPut(playerId) { linkedSetOf() }.addAll(ids)
        }

        batch.events.forEach { event ->
            when (event) {
                is MatchEndedEvent -> if (event.completion == MatchCompletion.COMPLETED) {
                    event.completedPlayerIds.forEach { add(it, listOf(SichuanAchievementIds.MATCH_COMPLETED)) }
                }

                is RoundSettledEvent -> if (event.kind == RoundSettlementKind.WIN) {
                    event.winGroups.filter { it.source == WinGroupSource.WIN_SETTLEMENT }.forEach { group ->
                        group.winners.forEach { winner ->
                            val fans = winner.detailFields.filter { it.id == SichuanWinSettlementIds.FAN_FIELD }
                                .flatMap { it.entries }
                                .mapNotNullTo(mutableSetOf()) { SichuanWinSettlementIds.fanType(it.id) }
                            add(winner.playerId, SichuanAchievementIds.forFans(fans))
                        }
                    }
                }

                else -> Unit
            }
        }
        return achievements
    }
}
