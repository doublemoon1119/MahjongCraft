package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一次權威交易中與對局數據有關的內容。
 *
 * [revision] 跟著對局存檔，同一場的更新依提交順序遞增。伺服器異常停止後，對局可能從較早的存檔繼續；與存檔的修訂比較，
 * 就能知道哪些內容已經作廢。
 *
 * @property matchId 場次 UUID。
 * @property ruleModuleId 規則模組的 namespaced ID。
 * @property revision 交易後的決策修訂，見 `Game.decisionRevision`。移除對局的交易為移除前的修訂加一。
 * @property participants 這次交易開始對局時的全部玩家。不是開局的交易為 null。
 * @property win 這次交易的和牌結算。沒有時為 null。
 * @property contributions 這次交易列入統計項目的內容。同一位玩家的同一個項目最多一筆。
 * @property winRecords 這次交易中各個贏家的和牌內容。每位贏家最多一筆，有內容時 [win] 不為 null。
 * @property ending 這次交易結束對局的方式。對局還在進行時為 null。
 */
@MahjongCraftPlatformApi
data class MatchStatisticsUpdate(
    val matchId: Uuid,
    val ruleModuleId: String,
    val revision: Long,
    val participants: List<StatisticsParticipant>? = null,
    val win: RoundWinRecord? = null,
    val contributions: List<StatisticsContribution> = emptyList(),
    val winRecords: List<StatisticsWinRecord> = emptyList(),
    val ending: MatchStatisticsEnding? = null,
) {
    init {
        require(revision >= 0L) { "Statistics revision must not be negative" }
        require(participants != null || win != null || contributions.isNotEmpty() || ending != null) { "A statistics update must not be empty" }
        require(contributions.distinctBy { it.playerId to it.itemId }.size == contributions.size) { "A player must have one contribution per item" }
        require(winRecords.distinctBy { it.playerId }.size == winRecords.size) { "A winner must have one win record" }
        require(win?.winnerIds.orEmpty().containsAll(winRecords.map { it.playerId })) { "Win records must belong to the winners" }
        require(participants == null || participants.isNotEmpty()) { "A started match must have participants" }
    }
}
