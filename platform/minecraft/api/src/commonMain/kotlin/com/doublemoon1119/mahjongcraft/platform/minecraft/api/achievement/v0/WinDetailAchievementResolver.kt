package com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchCompletion
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettlementKind
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinGroupSource
import kotlin.uuid.Uuid

/**
 * 依胡牌詳情列出的番種與對局結束判定的成果。
 *
 * - 對局正常打完時，每位完成的玩家取得 [matchCompletedAchievementId]。
 * - 每次胡牌結算依贏家詳情中 [entryFieldId] 欄位的條目授予成果。胡牌後本局繼續時，每次胡牌各自判定。
 *
 * @property ruleModuleId 對應的規則模組識別碼。
 * @property matchCompletedAchievementId 正常打完一場對局的成果 ID。
 * @property entryFieldId 胡牌詳情中列出番種的欄位 ID。
 * @property achievementsForEntries 由一位贏家這次胡牌的所有條目 ID 取得成果 ID。同一條目只列一次，沒有條目時傳入空集合。
 *   沒有成果時回傳空集合。
 */
class WinDetailAchievementResolver(
    override val ruleModuleId: String,
    private val matchCompletedAchievementId: String,
    private val entryFieldId: String,
    private val achievementsForEntries: (entryIds: Set<String>) -> Set<String>,
) : GameAchievementResolver {
    override fun resolve(batch: CommittedMatchEventBatch): Map<Uuid, Set<String>> {
        val achievements = mutableMapOf<Uuid, MutableSet<String>>()
        fun add(playerId: Uuid, ids: Set<String>) {
            if (ids.isNotEmpty()) achievements.getOrPut(playerId) { linkedSetOf() }.addAll(ids)
        }

        batch.events.forEach { event ->
            when (event) {
                is MatchEndedEvent -> if (event.completion == MatchCompletion.COMPLETED) {
                    event.completedPlayerIds.forEach { add(it, setOf(matchCompletedAchievementId)) }
                }

                is RoundSettledEvent -> if (event.kind == RoundSettlementKind.WIN) {
                    event.winGroups.filter { it.source == WinGroupSource.WIN_SETTLEMENT }.flatMap { it.winners }.forEach { winner ->
                        val entryIds = winner.detailFields.filter { it.id == entryFieldId }.flatMap { it.entries }.mapTo(linkedSetOf()) { it.id }
                        add(winner.playerId, achievementsForEntries(entryIds))
                    }
                }

                else -> Unit
            }
        }
        return achievements
    }
}
