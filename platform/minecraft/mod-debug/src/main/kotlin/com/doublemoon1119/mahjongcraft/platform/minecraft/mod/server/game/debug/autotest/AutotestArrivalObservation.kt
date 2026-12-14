package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.ServerLoopSampleListener
import kotlin.uuid.Uuid

/**
 * 伺服器自動測試的主迴圈觀察：每段牌局等待的「抵達的快刻」（[AutotestFastArrivals]），以及每次加速結束後伺服器回到原速的確認。
 *
 * - 由主迴圈 mixin 在每一輪開頭呼叫 [onLoopSample]，由伺服器刻結束事件呼叫 [onTickEnd]。
 * - 同時最多一段等待在觀察中（[begin] 到 [finish] 或 [interrupt]）。每一輪開頭與刻結束時，以 [begin] 給的判斷把已回房或不可能回房的
 *   場次關閉；開頭在算得分之前關閉，刻結束在記下得分之後關閉。
 * - 每段等待的結果只由一方記錄：等待的一方以 [finish] 結束時由它記錄；關服時以 [interrupt] 拿走的由關服記錄，之後等待的一方的
 *   [finish] 回傳 false。
 * - 回到原速的確認（[RestoreRecord]）在加速的控制器要求改回原速時開始等，記下第一個以原速（每刻 50 毫秒）排程的一輪。
 *   關服前都沒有這樣的一輪時記為沒有確認。
 * - 只在伺服器主執行緒上使用。
 */
internal class AutotestArrivalObservation : ServerLoopSampleListener {
    /** 觀察中的一段等待。 */
    private class Window(val tracker: AutotestFastArrivals, val closeReason: (Uuid) -> String?)

    /**
     * 一次加速結束後回到原速的確認。
     *
     * @property label 加速的牌局步驟名稱。
     * @property windowId 加速所在的觀察窗口。
     */
    class RestoreRecord(val label: String, val windowId: Uuid) {
        /** 開始等確認之後收到的主迴圈通知數。 */
        var samples: Long = 0L
            private set

        /** 第幾個通知以原速排程；還沒有時為 null。 */
        var confirmedAtSample: Long? = null
            private set

        /**
         * 主迴圈的一輪開始。
         *
         * @param scheduledIntervalNanos 這一輪排下一刻用的間隔。
         */
        fun onLoopSample(scheduledIntervalNanos: Long) {
            if (confirmedAtSample != null) return
            samples++
            if (scheduledIntervalNanos == AutotestFastArrivals.NORMAL_INTERVAL_NANOS) confirmedAtSample = samples
        }
    }

    /** 觀察中的等待；沒有時為 null。 */
    private var window: Window? = null

    /** 開始等確認的加速，依開始等的順序。 */
    private val restores = mutableListOf<RestoreRecord>()

    /**
     * 開始觀察一段等待。
     *
     * @param matchIds 要觀察的場次，每一場的計數從 0 開始。
     * @param closeReason 依權威狀態判斷一場是否該關閉：已回房或不可能回房時回傳原因，還在進行時回傳 null。
     * @return 這段等待的計數。
     * @throws IllegalStateException 已有一段等待在觀察中時拋出。
     */
    fun begin(matchIds: Collection<Uuid>, closeReason: (Uuid) -> String?): AutotestFastArrivals {
        check(window == null) { "Another wait is being observed" }
        val tracker = AutotestFastArrivals()
        tracker.open(matchIds)
        window = Window(tracker, closeReason)
        reconcile()
        return tracker
    }

    /**
     * 等待的一方結束觀察：還在觀察中的場次以 [reason] 關閉。
     *
     * @param tracker [begin] 回傳的計數。
     * @param reason 原因，例如等待結束。
     * @return 這段等待仍由等待的一方記錄時為 `true`；已被 [interrupt] 拿走時為 `false`。
     */
    fun finish(tracker: AutotestFastArrivals, reason: String): Boolean {
        val current = window?.takeIf { it.tracker === tracker } ?: return false
        current.tracker.closeAll(reason)
        window = null
        return true
    }

    /**
     * 關服時結束觀察：還在觀察中的場次以 [reason] 關閉，這段等待改由呼叫端記錄。
     *
     * @param reason 原因。
     * @return 觀察中的等待的計數；沒有時為 null。
     */
    fun interrupt(reason: String): AutotestFastArrivals? {
        val current = window ?: return null
        current.tracker.closeAll(reason)
        window = null
        return current.tracker
    }

    /**
     * 一次加速的控制器要求改回原速：開始等主迴圈以原速排程。
     *
     * @param label 加速的牌局步驟名稱。
     * @param windowId 加速所在的觀察窗口。
     * @return 這次的確認紀錄。
     */
    fun awaitRestore(label: String, windowId: Uuid): RestoreRecord = RestoreRecord(label, windowId).also { restores += it }

    /** @return 開始等確認的加速，依開始等的順序。 */
    fun restoreRecords(): List<RestoreRecord> = restores.toList()

    override fun onLoopSample(arrivalIntervalNanos: Long?, scheduledIntervalNanos: Long, frozen: Boolean) {
        reconcile()
        window?.tracker?.onLoopSample(arrivalIntervalNanos, scheduledIntervalNanos, frozen)
        restores.forEach { it.onLoopSample(scheduledIntervalNanos) }
    }

    /** 一刻結束：先記下這一刻得分的場次，再關閉已回房或不可能回房的場次。 */
    fun onTickEnd() {
        window?.tracker?.onTickEnd()
        reconcile()
    }

    /** 以權威狀態關閉已回房或不可能回房的場次。 */
    private fun reconcile() {
        val current = window ?: return
        for (matchId in current.tracker.openMatches()) {
            current.closeReason(matchId)?.let { current.tracker.close(matchId, it) }
        }
    }
}
