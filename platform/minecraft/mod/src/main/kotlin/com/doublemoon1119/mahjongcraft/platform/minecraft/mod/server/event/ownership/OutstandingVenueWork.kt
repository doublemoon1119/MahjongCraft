package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationPreparation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 各場地已加入呈現佇列、還沒結算的工作數量，包括還在排隊、執行中與等待遊戲時間的工作。可從任何執行緒讀寫。
 *
 * - 在加入準備內以 [begin] 計入：同時登記撤銷，沒有被接受時當場扣回；被接受時回傳的結算動作在項目結算時扣回。
 * - 被接受的項目恰好結算一次，所以數量回到零就表示這個場地沒有未完成的呈現工作。
 * - 項目的本體沒有正常走完就結算時（丟錯、取消，或沒有執行就隨佇列結束而結算），場地記為有中斷的呈現（[isIncomplete]）：
 *   桌上可能少了那份工作該擺出的內容。之後桌子清掉重擺（[repaired]），或一局的發牌從頭到尾擺完而且期間沒有新的中斷
 *   （[incompleteMark] 與 [repairedSince]）時忘記。
 */
class OutstandingVenueWork {
    /** 以場地索引、大於零的數量。 */
    private val counts = ConcurrentHashMap<Uuid, Int>()

    /** 有中斷的呈現的場地，值是這個場地累計的中斷次數，每次中斷加一。 */
    private val incomplete = ConcurrentHashMap<Uuid, Long>()

    /**
     * 在加入準備內計入一份 [venueId] 的工作。
     *
     * @param venueId 場地。
     * @param preparation 這次加入的準備，沒有被接受時扣回。
     * @param operation 診斷記錄使用的工作名稱。
     * @return 這份工作。本體正常走完時呼叫 [Entry.finished]；[Entry.settlement] 加入被接受的項目的結算清單。
     */
    fun begin(venueId: Uuid, preparation: PresentationPreparation, operation: String): Entry {
        counts.merge(venueId, 1, Int::plus)
        preparation.onRollback("forget the outstanding work of $operation") { end(venueId) }
        return Entry(venueId, operation)
    }

    /**
     * [venueId] 是否有中斷的呈現，見類別說明。
     *
     * @param venueId 場地。
     * @return 有時為 true。
     */
    fun isIncomplete(venueId: Uuid): Boolean = incomplete.containsKey(venueId)

    /**
     * 桌子已清掉重擺，忘記 [venueId] 先前中斷的呈現。
     *
     * @param venueId 場地。
     */
    fun repaired(venueId: Uuid) {
        incomplete.remove(venueId)
    }

    /**
     * 目前的中斷標記，在整桌重擺開始時讀取，擺完時交給 [repairedSince]。
     *
     * @param venueId 場地。
     * @return 標記。沒有中斷時為 null。
     */
    fun incompleteMark(venueId: Uuid): Long? = incomplete[venueId]

    /**
     * 整桌從頭擺完：從 [mark] 之後沒有新的中斷時，忘記 [venueId] 先前中斷的呈現。
     *
     * @param venueId 場地。
     * @param mark 開始擺放時的 [incompleteMark]。
     */
    fun repairedSince(venueId: Uuid, mark: Long?) {
        if (mark != null) incomplete.remove(venueId, mark)
    }

    /**
     * [venueId] 是否還有未結算的工作。
     *
     * @param venueId 場地。
     * @return 有時為 true。
     */
    fun has(venueId: Uuid): Boolean = (counts[venueId] ?: 0) > 0

    /**
     * 扣回一份工作。
     *
     * @param venueId 場地。
     */
    private fun end(venueId: Uuid) {
        counts.computeIfPresent(venueId) { _, count -> (count - 1).takeIf { it > 0 } }
    }

    /**
     * 一份計入的工作。
     *
     * @property venueId 場地。
     * @param operation 診斷記錄使用的工作名稱。
     */
    inner class Entry internal constructor(private val venueId: Uuid, operation: String) {
        /** 本體已正常走完。 */
        @Volatile
        private var finished = false

        /** 項目結算時扣回這份工作；本體沒有正常走完時記下中斷的呈現。 */
        val settlement: PresentationSettlementAction = PresentationSettlementAction("forget the outstanding work of $operation", worldAffine = false) {
            if (!finished) incomplete.merge(venueId, 1L, Long::plus)
            end(venueId)
        }

        /** 標記本體已正常走完，在本體的最後呼叫。 */
        fun finished() {
            finished = true
        }
    }
}
