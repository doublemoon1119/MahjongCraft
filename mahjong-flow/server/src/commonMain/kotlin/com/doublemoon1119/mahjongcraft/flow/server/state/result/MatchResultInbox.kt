package com.doublemoon1119.mahjongcraft.flow.server.state.result

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * [AuthoritativeStateStore] 的終局事實收件匣。所有方法都是執行緒安全的，不取權威交易鎖。
 *
 * - 事實依場地分組，每組依序號排列。
 * - 有事實的場地排成輪流的順序：場地第一次有事實、或事實全部確認後再有事實時排到最後；取用時從最前面開始，取到的場地
 *   排到最後。所以剛取過的場地即使確認後馬上又有事實，也排在其他等待中的場地之後。
 */
@OptIn(ExperimentalAtomicApi::class)
internal class MatchResultInbox {
    /**
     * 收件匣的內容。整份一起替換。
     *
     * @property byVenue 每個場地尚未確認的事實，依序號排列，不會是空的。沒有事實的場地不在其中。
     * @property turns [byVenue] 中的場地，依輪到的順序排列。
     * @property watermark 已登記的最大序號。沒有登記過時為 0。
     */
    private data class Contents(
        val byVenue: Map<Uuid, List<MatchResultFact>>,
        val turns: List<Uuid>,
        val watermark: Long,
    )

    /** 目前的內容。 */
    private val contents = AtomicReference(Contents(byVenue = emptyMap(), turns = emptyList(), watermark = 0L))

    /**
     * 加入同一次提交登記的事實，同時更新水位。
     *
     * @param facts 依序號排列的事實。
     */
    fun append(facts: List<MatchResultFact>) {
        if (facts.isEmpty()) return
        update { current ->
            val turns = current.turns.toMutableList()
            val byVenue = facts.fold(current.byVenue) { byVenue, fact ->
                if (fact.venueId !in byVenue) turns += fact.venueId
                byVenue + (fact.venueId to byVenue[fact.venueId].orEmpty() + fact)
            }
            current.copy(byVenue = byVenue, turns = turns, watermark = facts.last().sequence)
        }
    }

    /**
     * 依輪流順序取出最前面幾個場地各自最前面的一筆，取到的場地排到最後。不會移除事實。
     *
     * @param limit 最多取幾個場地，每個場地一筆。必須大於 0。
     * @return 事實，依取用順序排列。
     */
    fun pending(limit: Int): List<MatchResultFact> {
        require(limit > 0) { "Limit must be positive" }
        var taken = emptyList<MatchResultFact>()
        update { current ->
            val served = current.turns.take(limit)
            taken = served.map { current.byVenue.getValue(it).first() }
            current.copy(turns = current.turns.drop(served.size) + served)
        }
        return taken
    }

    /**
     * @param venueId 場地。
     * @return 這個場地序號最小的未確認事實。沒有時為 null。
     */
    fun oldest(venueId: Uuid): MatchResultFact? = contents.load().byVenue[venueId]?.first()

    /**
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 這一場的事實是否還沒確認。
     */
    fun has(venueId: Uuid, matchId: Uuid): Boolean = contents.load().byVenue[venueId]?.any { it.result.matchId == matchId } == true

    /**
     * 確認序號完全相同的一筆。場地的事實全部確認後離開輪流順序。
     *
     * @param sequence 事實的序號。
     * @return 有移除時為 true。
     */
    fun acknowledge(sequence: Long): Boolean {
        var removed = false
        update { current ->
            val entry = current.byVenue.entries.firstOrNull { (_, facts) -> facts.any { it.sequence == sequence } }
            removed = entry != null
            if (entry == null) return@update current
            val remaining = entry.value.filterNot { it.sequence == sequence }
            if (remaining.isEmpty()) {
                current.copy(byVenue = current.byVenue - entry.key, turns = current.turns - entry.key)
            } else {
                current.copy(byVenue = current.byVenue + (entry.key to remaining))
            }
        }
        return removed
    }

    /** @return 已登記的最大序號。沒有登記過時為 0。 */
    fun watermark(): Long = contents.load().watermark

    /** 清空所有未確認的事實。水位不變。 */
    fun clear() {
        update { current -> current.copy(byVenue = emptyMap(), turns = emptyList()) }
    }

    /**
     * 以 [transform] 替換內容，與其他執行緒競爭時重算。
     *
     * @param transform 由目前內容算出新內容。可能執行多次，只有最後一次的結果生效。
     */
    private inline fun update(transform: (Contents) -> Contents) {
        while (true) {
            val current = contents.load()
            if (contents.compareAndSet(current, transform(current))) return
        }
    }
}
