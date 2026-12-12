package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import kotlinx.coroutines.Job
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 依結果累計受測牌桌上每次有結果的 AI 決策，供步驟比較前後兩次讀數。
 *
 * - 受測牌桌是以 [track] 登記過場次的牌桌；其他牌桌的結果不計。
 * - 全部受測牌桌合計之外，也依建立決策請求時的場次分開累計。結果的牌桌必須是那一場登記時的牌桌才算進那一場；否則只算進合計與
 *   [untracked]，例如場次識別碼傳錯、或忘了登記。換場後前一場晚到的結果仍算進前一場。
 * - 合計與各場的累計數分別更新，每種結果也逐項讀取；讀取期間仍有回報時，各數值可能來自不同時點。需要一致的讀數時，先等回報決策
 *   結果的工作結束（[settledSince]）。
 * - 只計 AI 決策執行器回報的結果：策略算出、等待逾時、先前的呼叫仍未結束與策略失敗。指令驗證失敗後改用預設指令的情況不在其中。
 * - 回報可能來自任何執行緒；登記與計數都使用並行容器與原子操作，不讀其他可變狀態。
 */
internal class AutotestAiDecisionCounter : AiDecisionObserver {
    /**
     * 一場登記的牌桌與依 [AiDecisionOutcome] 順序排列的累計數。
     *
     * @property tableId 登記時的牌桌。
     */
    private class MatchCounts(val tableId: Uuid) {
        /** 依 [AiDecisionOutcome] 順序排列的累計數。 */
        val counts = AtomicLongArray(AiDecisionOutcome.entries.size)
    }

    /** 依 [AiDecisionOutcome] 順序排列的累計數。 */
    private val counts = AtomicLongArray(AiDecisionOutcome.entries.size)

    /** 登記過場次的牌桌。 */
    private val tables = ConcurrentHashMap.newKeySet<Uuid>()

    /** 登記的每一場。 */
    private val countsByMatch = ConcurrentHashMap<Uuid, MatchCounts>()

    /** 受測牌桌上不屬於登記場次、或牌桌與登記時不同的結果數。 */
    private val untrackedCount = AtomicLong()

    /** 受測牌桌上不屬於登記場次、或牌桌與登記時不同的結果數。 */
    val untracked: Long get() = untrackedCount.get()

    /**
     * 登記一場，之後它的結果分開累計。已登記時保留原本的牌桌與累計數。在那一場的決策可能開始之前呼叫。
     *
     * @param tableId 這一場的牌桌。
     * @param matchId 場次識別碼。
     */
    fun track(tableId: Uuid, matchId: Uuid) {
        tables += tableId
        countsByMatch.putIfAbsent(matchId, MatchCounts(tableId))
    }

    override fun onDecision(gameId: Uuid, matchId: Uuid, outcome: AiDecisionOutcome, latency: Duration) {
        if (gameId !in tables) return
        counts.incrementAndGet(outcome.ordinal)
        val match = countsByMatch[matchId]?.takeIf { it.tableId == gameId }
        if (match == null) untrackedCount.incrementAndGet() else match.counts.incrementAndGet(outcome.ordinal)
    }

    /**
     * 目前的累計數。
     *
     * @return 讀數。
     */
    fun read(): Count = counts.toCount()

    /**
     * 一場目前的累計數。
     *
     * @param matchId 場次識別碼。
     * @return 讀數。登記後還沒有任何有結果的決策時，每種結果都是 0；沒有登記時為 null。
     */
    fun read(matchId: Uuid): Count? = countsByMatch[matchId]?.counts?.toCount()

    /**
     * 把累計數轉成讀數。
     *
     * @return 讀數。
     */
    private fun AtomicLongArray.toCount(): Count = Count(AiDecisionOutcome.entries.associateWith { get(it.ordinal) })

    /**
     * [work] 已自行結束時，自 [start] 以來的次數。AI 決策的結果由 [work] 底下的工作回報，它結束後不會再有結果。
     *
     * @param start 起算的讀數。
     * @param work 回報 AI 決策結果的工作所屬的工作。
     * @return 期間的次數。[work] 還在執行或被取消時為 null，可能還有結果沒有回報。
     */
    fun settledSince(start: Count, work: Job): Count? = if (work.isCompleted && !work.isCancelled) read() - start else null

    /**
     * 一次讀數，或兩次讀數之間的差。
     *
     * @property byOutcome 各結果的次數。
     */
    data class Count(val byOutcome: Map<AiDecisionOutcome, Long>) {
        /** 沒有等到策略結果而改用固定命令的次數。 */
        val anomalies: Long get() = byOutcome.filterKeys { it != AiDecisionOutcome.DECIDED }.values.sum()

        /**
         * 這次讀數減去較早的讀數。
         *
         * @param earlier 較早的讀數。
         * @return 兩次之間的次數。
         */
        operator fun minus(earlier: Count): Count = Count(byOutcome.mapValues { (outcome, count) -> count - earlier.of(outcome) })

        /**
         * 兩段次數的總和。
         *
         * @param other 另一段次數。
         * @return 總和。
         */
        operator fun plus(other: Count): Count = Count(AiDecisionOutcome.entries.associateWith { of(it) + other.of(it) })

        /**
         * 一種結果的次數。
         *
         * @param outcome 結果。
         * @return 次數；沒有記錄時為 0。
         */
        fun of(outcome: AiDecisionOutcome): Long = byOutcome[outcome] ?: 0

        /**
         * 寫成報告的量測值。
         *
         * @param name 量測對象。
         * @return 各結果的次數，名稱為結果的小寫名稱加上 `Count`。
         */
        fun timing(name: String): AutotestTiming = AutotestTiming(name, AiDecisionOutcome.entries.associate { "${it.name.lowercase()}Count" to of(it) })

        companion object {
            /** 沒有任何決策。 */
            val NONE: Count = Count(emptyMap())

            /**
             * 從報告的量測值讀回次數。
             *
             * @param timing [timing] 寫出的量測值。
             * @return 次數。量測值缺少任一種結果時為 null。
             */
            fun fromTiming(timing: AutotestTiming): Count? = AiDecisionOutcome.entries
                .associateWith { timing.values["${it.name.lowercase()}Count"] ?: return null }
                .let(::Count)
        }
    }
}
