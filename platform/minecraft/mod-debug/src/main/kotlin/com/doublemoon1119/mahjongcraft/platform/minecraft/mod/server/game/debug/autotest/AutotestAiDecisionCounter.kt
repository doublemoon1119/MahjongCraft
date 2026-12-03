package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 依結果累計測試牌桌上每次有結果的 AI 決策，供步驟比較前後兩次讀數。
 *
 * 只計 AI 決策執行器回報的結果：策略算出、等待逾時、先前的呼叫仍未結束與策略失敗。指令驗證失敗後改用預設指令的情況不在其中。
 * 回報可能來自任何執行緒，計數以原子操作累計。
 *
 * @property tracked 判斷一張牌桌是否為受測牌桌。
 */
internal class AutotestAiDecisionCounter(private val tracked: (Uuid) -> Boolean) : AiDecisionObserver {
    /** 依 [AiDecisionOutcome] 順序排列的累計數。 */
    private val counts = AtomicLongArray(AiDecisionOutcome.entries.size)

    override fun onDecision(gameId: Uuid, outcome: AiDecisionOutcome, latency: Duration) {
        if (tracked(gameId)) counts.incrementAndGet(outcome.ordinal)
    }

    /**
     * 目前的累計數。
     *
     * @return 讀數。
     */
    fun read(): Count = Count(AiDecisionOutcome.entries.associateWith { counts.get(it.ordinal) })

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
