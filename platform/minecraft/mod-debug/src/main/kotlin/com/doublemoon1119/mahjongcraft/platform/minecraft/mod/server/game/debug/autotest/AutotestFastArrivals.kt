package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlin.uuid.Uuid

/**
 * 一段牌局等待期間，每一場「抵達的快刻」的計數：證明加速真的讓這一場的刻以快間隔排程並抵達。
 *
 * - 一刻算進某一場，需要：排這一刻期限的那一輪以快間隔排程、當時這一場在觀察中且世界沒有凍結；這一刻抵達的那一輪世界沒有凍結、
 *   這一場仍在觀察中。只看設定的刻速或這一輪新取樣的間隔都不算。
 * - 每一輪開頭（[onLoopSample]）算出這一刻得分的場次，刻結束時（[onTickEnd]）才記進計數；這一場在這一刻中回到房間也照記。
 * - 呼叫端在每一輪開頭與每刻結束時，先以權威狀態把已回房或不可能回房的場次 [close]，再呼叫 [onLoopSample]；刻結束時先 [onTickEnd]
 *   再關閉。
 * - 每一場第一次 [open] 時計數為 0；關閉後不再得分，記下第一次關閉的原因。同一桌的新場次是另一個識別碼，從 0 開始。
 * - 只在伺服器主執行緒上使用。
 *
 * @property normalIntervalNanos 原速的每刻間隔；比它短才算快。
 */
internal class AutotestFastArrivals(private val normalIntervalNanos: Long = NORMAL_INTERVAL_NANOS) {
    /** 每一場的計數，依第一次開始觀察的順序。 */
    private val counts = LinkedHashMap<Uuid, Long>()

    /** 仍在觀察中的場次。 */
    private val open = LinkedHashSet<Uuid>()

    /** 每一場第一次關閉的原因。 */
    private val closeReasons = HashMap<Uuid, String>()

    /** 上一輪以快間隔排程時在觀察中的場次；上一輪不是快間隔、世界凍結或還沒有上一輪時為空。 */
    private var scheduledFast: Set<Uuid> = emptySet()

    /** 這一輪抵達的刻得分的場次，刻結束時記進計數。 */
    private var pending: Set<Uuid> = emptySet()

    /** 每一場在觀察中時收到的主迴圈通知數，依第一次開始觀察的順序。 */
    private val samples = LinkedHashMap<Uuid, Long>()

    /** 有場次在觀察中時收到的主迴圈通知數。 */
    var samplesWhileOpen: Long = 0L
        private set

    /**
     * 開始觀察這些場次。已觀察過的場次保留原本的計數；已關閉的不再打開。
     *
     * @param matchIds 場次。
     */
    fun open(matchIds: Collection<Uuid>) {
        for (matchId in matchIds) {
            if (counts.putIfAbsent(matchId, 0L) == null) {
                samples[matchId] = 0L
                open += matchId
            }
        }
    }

    /**
     * 結束觀察一場。已關閉時不改變原因。
     *
     * @param matchId 場次。
     * @param reason 原因，例如回到房間或等待失敗。
     */
    fun close(matchId: Uuid, reason: String) {
        if (open.remove(matchId)) closeReasons[matchId] = reason
    }

    /**
     * 結束觀察所有還在觀察中的場次。
     *
     * @param reason 原因。
     */
    fun closeAll(reason: String) {
        open.toList().forEach { close(it, reason) }
    }

    /** @return 仍在觀察中的場次。 */
    fun openMatches(): Set<Uuid> = open.toSet()

    /**
     * 主迴圈一輪開頭：算出這一輪抵達的刻得分的場次，並記下這一輪排程時的場次。
     *
     * @param arrivalIntervalNanos 排定這一輪抵達的期限所用的間隔；不知道時為 null。
     * @param scheduledIntervalNanos 這一輪排下一刻用的間隔。
     * @param frozen 世界是否凍結（包括單步）。
     */
    fun onLoopSample(arrivalIntervalNanos: Long?, scheduledIntervalNanos: Long, frozen: Boolean) {
        if (open.isNotEmpty()) samplesWhileOpen++
        for (matchId in open) samples[matchId] = samples.getValue(matchId) + 1
        val arrivedFast = !frozen && arrivalIntervalNanos != null && arrivalIntervalNanos < normalIntervalNanos
        pending = if (arrivedFast) scheduledFast.intersect(open) else emptySet()
        scheduledFast = if (!frozen && scheduledIntervalNanos < normalIntervalNanos) open.toSet() else emptySet()
    }

    /** 一刻結束：把這一輪得分的場次記進計數。 */
    fun onTickEnd() {
        for (matchId in pending) counts[matchId] = counts.getValue(matchId) + 1
        pending = emptySet()
    }

    /** @return 每一場的計數，依開始觀察的順序。 */
    fun counts(): Map<Uuid, Long> = LinkedHashMap(counts)

    /** @return 每一場在觀察中時收到的主迴圈通知數，依開始觀察的順序。 */
    fun samples(): Map<Uuid, Long> = LinkedHashMap(samples)

    /**
     * @param matchId 場次。
     * @return 這一場第一次關閉的原因；還在觀察中或沒有觀察過時為 null。
     */
    fun closeReason(matchId: Uuid): String? = closeReasons[matchId]

    /**
     * 檢查每一場的計數是否符合這段等待的模式。
     *
     * @param accelerated 這段等待是否有加速。
     * @return 符合時為 null；否則為說明，列出不符合的場次、計數與關閉原因。沒有收到任何主迴圈通知時一律不符合。
     */
    fun mismatch(accelerated: Boolean): String? {
        if (counts.isEmpty()) return "No match was observed"
        if (samplesWhileOpen == 0L) return "No server loop sample arrived while matches were observed"
        val wrong = counts.filter { (_, count) -> if (accelerated) count == 0L else count != 0L }
        if (wrong.isEmpty()) return null
        return wrong.entries.joinToString(prefix = if (accelerated) "No fast arrival: " else "Fast arrivals at normal speed: ") { (matchId, count) ->
            "$matchId=$count (${closeReasons[matchId] ?: "still observed"})"
        }
    }

    companion object {
        /** 原版每刻 50 毫秒。 */
        const val NORMAL_INTERVAL_NANOS: Long = 50_000_000L
    }
}
