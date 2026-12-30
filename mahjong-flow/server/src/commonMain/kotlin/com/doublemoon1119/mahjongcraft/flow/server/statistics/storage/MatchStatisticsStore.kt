package com.doublemoon1119.mahjongcraft.flow.server.statistics.storage

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import kotlin.uuid.Uuid

/**
 * 對局數據的儲存。只有打完的對局列入查詢。
 *
 * 內容與牌譜分開保存，牌譜的清理與刪除不影響對局數據。
 */
interface MatchStatisticsStore {
    /**
     * 記下一次權威交易的對局數據內容。同一場的更新必須依提交順序傳入。
     *
     * - 先撤回同一場修訂不小於這次更新的內容，因此重複傳入時不會重複計算。
     * - 對局打完時計算每位真人玩家的對局數據並列入查詢；中途終止的對局不列入。之後修訂更大的更新一律忽略。
     * - 沒有記下開局的對局無法得知完整內容，不列入對局數據，只能由 [importCompleted] 加入。
     *
     * @param update 對局數據內容。
     * @param committedAtEpochMillis 交易提交時間的 UTC 毫秒時間戳。
     * @return 這次列入查詢的對局，重複傳入讓它列入的更新時也會回傳。沒有列入時為 null。
     */
    suspend fun record(update: MatchStatisticsUpdate, committedAtEpochMillis: Long): CompletedMatchStatistics?

    /**
     * 讓內容與載入的存檔一致。必須在這次開啟的第一筆 [record] 之前呼叫。
     *
     * 對局數據與對局分開保存，伺服器異常停止後，存檔裡的對局可能比已經記下的內容舊：
     *
     * - 存檔中的對局撤回修訂大於存檔的內容。已經列入的結果也一併撤回，等對局重新打完再列入。
     * - 不在存檔中、還沒打完的對局不會再收到更新，刪除它的內容。
     * - 不在存檔中、已經打完的對局維持列入，包括開局與結束都在最後一次存檔之後的對局：玩家已經打完它，之後也不會再用同一個場次。
     *
     * @param savedRevisions 以場次 UUID 索引的決策修訂，包含存檔中的全部對局。
     */
    suspend fun reconcile(savedRevisions: Map<Uuid, Long>)

    /**
     * 加入已經打完的對局。已經列入或由 [record] 記下的對局保持不變。
     *
     * @param matches 對局數據。
     * @return 這次新加入的對局數。
     */
    suspend fun importCompleted(matches: List<CompletedMatchStatistics>): Int

    /**
     * 對局是否已經列入對局數據。
     *
     * @param matchId 場次 UUID。
     * @return 已經列入時為 true。
     */
    suspend fun isCounted(matchId: Uuid): Boolean

    /**
     * 查詢一位玩家的對局數據。
     *
     * @param playerId 玩家 UUID。
     * @param query 查詢條件。
     * @return 對局數據合計。沒有符合的對局時為 [PlayerStatistics.EMPTY]。
     */
    suspend fun readStatistics(playerId: Uuid, query: PlayerStatisticsQuery): PlayerStatistics

    /**
     * 查詢一位玩家打完過對局的規則。
     *
     * @param playerId 玩家 UUID。
     * @return 規則模組 ID，最近打過的在前。
     */
    suspend fun readPlayedRuleModuleIds(playerId: Uuid): List<String>

    /**
     * 刪除一場對局記下、還沒列入對局數據的內容。之後同一場的更新一律忽略，打完後可以由 [importCompleted] 加入。
     *
     * @param matchId 場次 UUID。
     */
    suspend fun discard(matchId: Uuid)

    /**
     * 查詢玩家的公開設定與資料狀態。
     *
     * @param playerIds 玩家 UUID，最多 [MAX_PLAYER_RECORDS] 位。
     * @return 以玩家 UUID 索引的結果，包含全部 [playerIds]。
     */
    suspend fun readPlayers(playerIds: Set<Uuid>): Map<Uuid, StatisticsPlayerRecord>

    /**
     * 查詢有已經列入的對局的全部玩家。
     *
     * @return 以玩家 UUID 索引的公開範圍。還沒選擇過的玩家為 null。
     */
    suspend fun readPlayersWithMatches(): Map<Uuid, PlayerStatisticsVisibility?>

    /**
     * 保存玩家選擇的公開範圍。
     *
     * @param playerId 玩家 UUID。
     * @param visibility 公開範圍。
     */
    suspend fun writeVisibility(playerId: Uuid, visibility: PlayerStatisticsVisibility)

    /**
     * 查詢玩家釘選的徽章。徽章的內容由平台決定，這裡只保存 ID。
     *
     * @param playerId 玩家 UUID。
     * @return 徽章 ID，依玩家排列的順序。沒有釘選時為空。
     */
    suspend fun readPinnedBadgeIds(playerId: Uuid): List<String>

    /**
     * 以新的內容取代玩家釘選的徽章。
     *
     * @param playerId 玩家 UUID。
     * @param badgeIds 徽章 ID，依顯示順序排列，不得重複。
     */
    suspend fun writePinnedBadgeIds(playerId: Uuid, badgeIds: List<String>)

    /** 查詢的上限。 */
    companion object {
        /** 一次 [readPlayers] 最多查詢的玩家數。 */
        const val MAX_PLAYER_RECORDS: Int = 200
    }
}
