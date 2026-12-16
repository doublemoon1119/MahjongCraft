package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActivePlayerDecisionStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTableFlag
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 牌局量測使用的決策計時查詢結果。
 *
 * - 每次開始量測時 [reset]：之前的結果作廢，量測開始前送出、之後才完成的查詢也不採用。
 * - 只採用量測開始後送出的查詢，所以查詢結果中沒有某一局，表示那一局在查詢當下沒有決策計時。
 * - 結果的年齡以查詢完成的刻計算，超過 [maxAgeTicks] 刻或還沒有結果時，狀態記為不明。
 * - 不是執行緒安全的；只在伺服器主執行緒上使用。
 *
 * @property maxAgeTicks 結果可以採用的最大年齡（刻）。
 */
internal class AutotestTimerCache(private val maxAgeTicks: Long) {
    /** 目前量測的代號。每次 [reset] 加一。 */
    private var generation = 0L

    /** 最近一次採用的查詢結果，以對局索引。還沒有時為 null。 */
    private var statuses: Map<Uuid, Map<Uuid, ActivePlayerDecisionStatus>>? = null

    /** 最近一次採用的查詢完成的刻。 */
    private var completedTick = 0L

    /** 目前量測是否有查詢還沒完成。 */
    var polling = false
        private set

    /** 開始新的量測：作廢之前的結果與還沒完成的查詢。 */
    fun reset() {
        generation++
        statuses = null
        polling = false
    }

    /**
     * 準備送出一筆查詢。
     *
     * @return 查詢的代號，交給 [complete]；目前量測已有查詢還沒完成時為 null。
     */
    fun beginPoll(): Long? {
        if (polling) return null
        polling = true
        return generation
    }

    /**
     * 一筆查詢結束。代號不是目前量測的查詢不採用。
     *
     * @param token [beginPoll] 給的代號。
     * @param result 查詢結果；查詢失敗時為 null。
     * @param tick 查詢完成的刻。
     * @return 這筆查詢屬於目前量測時為 `true`（失敗也算）。
     */
    fun complete(token: Long, result: Map<Uuid, Map<Uuid, ActivePlayerDecisionStatus>>?, tick: Long): Boolean {
        if (token != generation) return false
        polling = false
        if (result != null) {
            statuses = result
            completedTick = tick
        }
        return true
    }

    /**
     * 在 [tick] 時可採用的查詢結果的年齡。
     *
     * @param tick 取樣的刻。
     * @return 年齡（刻）；沒有可採用的結果時為 null。
     */
    fun ageTicks(tick: Long): Long? = (tick - completedTick).takeIf { statuses != null && it <= maxAgeTicks }

    /**
     * 一局在 [tick] 時的決策計時狀態。
     *
     * @param gameId 對局。
     * @param tick 取樣的刻。
     * @return 取樣狀態；沒有可採用的結果時為不明。
     */
    fun flags(gameId: Uuid, tick: Long): Set<AutotestTableFlag> {
        val current = statuses?.takeIf { tick - completedTick <= maxAgeTicks } ?: return setOf(AutotestTableFlag.TIMER_UNKNOWN)
        return timerFlags(current[gameId].orEmpty())
    }

    companion object {
        /**
         * 一局各座位的決策計時狀態對應的取樣狀態。
         *
         * @param statuses 這一局各座位的計時狀態。
         * @return 沒有任何座位時為沒有計時；否則為倒數中或已到期待處理，兩者可同時成立。
         */
        fun timerFlags(statuses: Map<Uuid, ActivePlayerDecisionStatus>): Set<AutotestTableFlag> {
            if (statuses.isEmpty()) return setOf(AutotestTableFlag.NO_TIMER)
            return statuses.values.mapTo(mutableSetOf()) { status ->
                val time = status.time
                val expired = time.isTimedOut || (time.baseRemaining <= Duration.ZERO && time.reserveRemaining <= Duration.ZERO)
                if (expired) AutotestTableFlag.TIMER_EXPIRED else AutotestTableFlag.TIMER_RUNNING
            }
        }
    }
}
