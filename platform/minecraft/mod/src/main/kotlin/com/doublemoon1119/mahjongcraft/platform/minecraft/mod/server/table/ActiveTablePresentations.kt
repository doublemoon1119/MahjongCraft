package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/**
 * 各張桌子各場次的表演識別碼：一次性的桌上表演實體只在它帶的識別碼仍有效時顯示。
 *
 * - 一張桌子的每一場各有一個識別碼。表演在生成時（發布器的工作在加入佇列時）以 [admit] 取得。
 * - 識別碼有效的條件：紀錄還在，而且紀錄的場次是場地目前的場次（讀 [currentMatch]）。場地換場或回到等待室後，
 *   舊場的識別碼立即無效，之前生成的表演（包括所在區塊沒有載入的）之後一律移除，不必等紀錄被修剪。
 * - 晚到的舊場工作：場地已不是它的場次時 [admit] 回傳 null，工作不生成表演，也不影響新的一場。
 * - debug 預覽與自動測試的展示桌沒有對局，以 [previewKey] 取得預覽識別碼，到 session 結束或 [endPreview] 為止有效。
 * - 識別碼被明確地作廢（[invalidate]、[removeVenue]、[endPreview]）時記下這張桌子，[drainRetiredVenues] 取出後由已載入實體的
 *   登記立即重新判斷這張桌子的實體。換場與回到等待室不經這裡，由登記比對已發布的狀態發現。
 * - 一個伺服器 session 一份。新的 session 從空的開始，只有存檔時保存、讀檔後匯入的候選識別碼（[importCandidate]）例外：
 *   - 候選識別碼不算有效，帶著它的表演等待（[isCandidate]），不確認也不移除；
 *   - 桌子接手存檔中的實體時以 [adoptCandidate] 生效，改為重建或桌子消失時以 [dropCandidate] 捨棄，之後帶著它的表演移除。
 * - 加入佇列的準備在提交的執行緒，清除與實體 tick 在伺服器執行緒；讀取、比對、移除與插入在同一個鎖內完成。
 *
 * @property currentMatch 讀已發布的權威狀態中場地目前的場次。場地沒有對局時為 null。
 */
class ActiveTablePresentations(private val currentMatch: (Uuid) -> Uuid?) {
    /** 失效表演的診斷記錄。 */
    private val logger = mahjongCraftLogger(ActiveTablePresentations::class)

    /** 各張桌子各場次的識別碼。 */
    private val keys = mutableMapOf<Uuid, MutableMap<Uuid, Uuid>>()

    /** 沒有對局的展示桌的預覽識別碼。 */
    private val previews = mutableMapOf<Uuid, Uuid>()

    /** 讀檔後匯入、等待接手判斷的識別碼：以桌子索引的場次與識別碼。 */
    private val candidates = mutableMapOf<Uuid, Pair<Uuid, Uuid>>()

    /** 識別碼被明確作廢、還沒被取出的桌子。 */
    private val retiredVenues = mutableSetOf<Uuid>()

    /**
     * 取得 [matchId] 這一場的識別碼，沒有時建立；同時移除這張桌子不屬於目前場次的紀錄。
     *
     * @param tableId 桌子。
     * @param matchId 表演所屬的場次。
     * @return 識別碼。場地目前的場次不是 [matchId] 時為 null。
     */
    fun admit(tableId: Uuid, matchId: Uuid): Uuid? = synchronized(this) {
        val current = currentMatch(tableId)
        pruneLocked(tableId, current)
        if (current != matchId) return null
        keys.getOrPut(tableId) { mutableMapOf() }.getOrPut(matchId) { Uuid.random() }
    }

    /**
     * 場地目前這一場的識別碼，沒有時建立。同 [admit]，場次取場地目前的場次。
     *
     * @param tableId 桌子。
     * @return 識別碼。場地沒有對局時為 null。
     */
    fun current(tableId: Uuid): Uuid? = synchronized(this) { currentMatch(tableId)?.let { matchId -> admit(tableId, matchId) } }

    /**
     * 讓 [matchId] 這一場目前的識別碼無效，之後的 [admit] 建立新的識別碼。用在同一場內替換表演。
     *
     * @param tableId 桌子。
     * @param matchId 場次。
     */
    fun invalidate(tableId: Uuid, matchId: Uuid) {
        synchronized(this) { if (removeLocked(tableId, matchId)) retiredVenues += tableId }
    }

    /**
     * 移除這張桌子不屬於場地目前場次的紀錄。場地沒有對局時全部移除。
     *
     * @param tableId 桌子。
     */
    fun prune(tableId: Uuid) {
        synchronized(this) { pruneLocked(tableId, currentMatch(tableId)) }
    }

    /**
     * 移除這張桌子的所有紀錄，包括目前場次的與預覽的。只在桌子確定消失時呼叫。
     *
     * @param tableId 桌子。
     */
    fun removeVenue(tableId: Uuid) {
        synchronized(this) {
            val removedKeys = keys.remove(tableId) != null
            val removedPreview = previews.remove(tableId) != null
            val removedCandidate = candidates.remove(tableId) != null
            if (removedKeys || removedPreview || removedCandidate) retiredVenues += tableId
        }
    }

    /**
     * 匯入存檔中 [tableId] 的識別碼作為候選。同一張桌子已有候選或已有紀錄時不變。
     *
     * @param tableId 桌子。
     * @param matchId 識別碼所屬的場次。
     * @param key 識別碼。
     */
    fun importCandidate(tableId: Uuid, matchId: Uuid, key: Uuid) {
        synchronized(this) { if (tableId !in candidates && tableId !in keys) candidates[tableId] = matchId to key }
    }

    /**
     * [key] 是否是 [tableId] 等待接手判斷的候選識別碼。
     *
     * @param tableId 桌子。
     * @param key 表演帶的識別碼。
     * @return 是候選時為 true。
     */
    fun isCandidate(tableId: Uuid, key: Uuid): Boolean = synchronized(this) { candidates[tableId]?.second == key }

    /**
     * 讓 [tableId] 的候選識別碼生效：它的場次仍是場地目前的場次時成為那一場的識別碼，否則捨棄。
     *
     * @param tableId 桌子。
     * @return 生效時為 true。
     */
    fun adoptCandidate(tableId: Uuid): Boolean = synchronized(this) {
        val (matchId, key) = candidates.remove(tableId) ?: return false
        if (currentMatch(tableId) != matchId) {
            retiredVenues += tableId
            return false
        }
        keys.getOrPut(tableId) { mutableMapOf() }[matchId] = key
        true
    }

    /**
     * 捨棄 [tableId] 的候選識別碼，帶著它的表演之後移除。
     *
     * @param tableId 桌子。
     */
    fun dropCandidate(tableId: Uuid) {
        synchronized(this) { if (candidates.remove(tableId) != null) retiredVenues += tableId }
    }

    /**
     * [matchId] 這一場已有的識別碼，不建立。
     *
     * @param tableId 桌子。
     * @param matchId 場次。
     * @return 識別碼。沒有時為 null。
     */
    fun existing(tableId: Uuid, matchId: Uuid): Uuid? = synchronized(this) { keys[tableId]?.get(matchId) }

    /**
     * 取得展示桌的預覽識別碼，沒有時建立。
     *
     * @param previewId 展示桌的合成識別碼，不是任何對局的場地。
     * @return 預覽識別碼。
     */
    fun previewKey(previewId: Uuid): Uuid = synchronized(this) { previews.getOrPut(previewId) { Uuid.random() } }

    /**
     * [tableId] 是否是預覽仍在進行的展示桌，見 [previewKey]。
     *
     * @param tableId 查詢的桌子識別碼。
     * @return 是預覽尚未結束的展示桌時為 true。
     */
    fun isPreview(tableId: Uuid): Boolean = synchronized(this) { tableId in previews }

    /**
     * 結束展示桌的預覽，之前生成的預覽表演之後一律移除。
     *
     * @param previewId 展示桌的合成識別碼。
     */
    fun endPreview(previewId: Uuid) {
        synchronized(this) { if (previews.remove(previewId) != null) retiredVenues += previewId }
    }

    /**
     * 取出識別碼被明確作廢的桌子，並清空紀錄。
     *
     * @return 從上次取出後識別碼被作廢的桌子。
     */
    fun drainRetiredVenues(): Set<Uuid> = synchronized(this) { retiredVenues.toSet().also { retiredVenues.clear() } }

    /**
     * 識別碼是否仍有效：是場地目前這一場的識別碼，或是仍在進行的預覽識別碼。
     *
     * @param tableId 桌子或展示桌。
     * @param key 表演帶的識別碼。
     * @return 仍有效時為 true。
     */
    fun isActive(tableId: Uuid, key: Uuid): Boolean = synchronized(this) {
        if (previews[tableId] == key) return true
        val matchId = currentMatch(tableId) ?: return false
        keys[tableId]?.get(matchId) == key
    }

    /**
     * 加入佇列時擷取的表演識別碼是否仍有效，見 [isActive]。加入時場地已不是這一場、或等待期間場地換場或這一場的識別碼被作廢時
     * 無效，工作不生成一次性的表演；無效時記一筆除錯紀錄。
     *
     * @param tableId 桌子識別碼。
     * @param key 加入佇列時擷取的表演識別碼。加入時場地已不是這一場時為 null。
     * @param operation 診斷記錄使用的名稱。
     * @return 仍有效時為 true。
     */
    fun confirm(tableId: Uuid, key: Uuid?, operation: String): Boolean {
        val active = key != null && isActive(tableId, key)
        if (!active) logger.debug("Skipped a table presentation cleared after it was queued: gameId={} operation={}", tableId, operation)
        return active
    }

    /**
     * 移除不屬於 [current] 的紀錄。呼叫端持有鎖。
     *
     * @param tableId 桌子。
     * @param current 場地目前的場次。沒有對局時為 null。
     */
    private fun pruneLocked(tableId: Uuid, current: Uuid?) {
        val byMatch = keys[tableId] ?: return
        byMatch.keys.retainAll { it == current }
        if (byMatch.isEmpty()) keys.remove(tableId)
    }

    /**
     * 移除一場的紀錄。呼叫端持有鎖。
     *
     * @param tableId 桌子。
     * @param matchId 場次。
     * @return 有紀錄被移除時為 true。
     */
    private fun removeLocked(tableId: Uuid, matchId: Uuid): Boolean {
        val byMatch = keys[tableId] ?: return false
        val removed = byMatch.remove(matchId) != null
        if (byMatch.isEmpty()) keys.remove(tableId)
        return removed
    }
}
