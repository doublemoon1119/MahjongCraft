package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking

import net.minecraft.core.BlockPos
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * 追蹤伺服器處理破壞要求的範圍，見 [AutotestBreakRequests]。
 *
 * - [open]／[close] 由呼叫 `handleBlockBreakAction` 的地方在同一次呼叫前後執行，只在伺服器主執行緒上；範圍外的判斷不算。
 * - 範圍內只收這位玩家在這個位置的判斷。
 * - 結果交給 [sink]；沒設時不追蹤。
 */
internal class BreakRequestTracker {
    /**
     * 開著的範圍。
     *
     * @property listener 伺服器端連線處理者。
     * @property sequence 預測序號。
     * @property playerId 玩家 UUID。
     * @property pos 位置。
     */
    private class Scope(val listener: Any, val sequence: Int, val playerId: UUID, val pos: BlockPos) {
        var decision: Boolean? = null
        var decisions = 0
    }

    /** 開著的範圍；只在伺服器主執行緒上讀寫。 */
    private var scope: Scope? = null

    /** 收結果的信箱；測試設定，沒設時不追蹤。 */
    @Volatile
    var sink: BreakRequestMailbox? = null

    /**
     * 要在處理開頭取消的要求。
     *
     * @property listener 伺服器端連線處理者。
     * @property pos 位置。
     */
    private class CancelTarget(val listener: Any, val pos: BlockPos)

    /** 下一次要在處理開頭取消的 `START_DESTROY_BLOCK` 要求，只用一次。 */
    private val cancelNext = AtomicReference<CancelTarget?>(null)

    /**
     * 讓這個連線在這個位置的下一次 `START_DESTROY_BLOCK` 處理在開頭就回傳（模擬載入器在判斷之前取消）。在送出之前立即呼叫，結束時
     * 以 [clearCancel] 清掉沒用到的。
     *
     * @param listener 伺服器端連線處理者。
     * @param pos 位置。
     */
    fun cancelNext(listener: Any, pos: BlockPos) {
        cancelNext.set(CancelTarget(listener, pos.immutable()))
    }

    /** 清掉沒用到的取消。 */
    fun clearCancel() {
        cancelNext.set(null)
    }

    /**
     * 破壞處理的開頭：符合 [cancelNext] 時消耗它並回傳 true。
     *
     * @param listener 伺服器端連線處理者。
     * @param pos 位置。
     * @param start 動作是否為 `START_DESTROY_BLOCK`。
     * @return 要取消時為 true。
     */
    fun shouldCancel(listener: Any, pos: BlockPos, start: Boolean): Boolean {
        if (!start) return false
        val current = cancelNext.get() ?: return false
        return current.listener === listener && current.pos == pos && cancelNext.compareAndSet(current, null)
    }

    /**
     * 開啟一次要求的範圍；沒設信箱時不開。
     *
     * @param listener 伺服器端連線處理者。
     * @param sequence 預測序號。
     * @param playerId 玩家 UUID。
     * @param pos 位置。
     * @return 開啟時為 true，之後要呼叫 [close] 與 [clear]。
     */
    fun open(listener: Any, sequence: Int, playerId: UUID, pos: BlockPos): Boolean {
        if (sink == null) return false
        scope = Scope(listener, sequence, playerId, pos)
        return true
    }

    /**
     * 記下一次破壞判斷；不在開著的範圍、或不是範圍的玩家與位置時不算。
     *
     * @param playerId 玩家 UUID。
     * @param pos 位置。
     * @param allowed 是否允許。
     */
    fun decide(playerId: UUID, pos: BlockPos, allowed: Boolean) {
        val current = scope ?: return
        if (current.playerId != playerId || current.pos != pos) return
        if (current.decisions == 0) current.decision = allowed
        current.decisions++
    }

    /**
     * 處理正常回傳：把結果交給信箱。
     *
     * @param blockId 這時伺服器上那個位置的方塊 ID。
     */
    fun close(blockId: String) {
        val current = scope ?: return
        sink?.publish(
            result = BreakRequestResult(
                listener = current.listener,
                sequence = current.sequence,
                playerId = current.playerId,
                pos = current.pos,
                decision = current.decision,
                decisions = current.decisions,
                blockId = blockId,
            ),
        )
    }

    /** 關掉範圍（正常回傳或丟出例外都要呼叫）。 */
    fun clear() {
        scope = null
    }
}
