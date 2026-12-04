package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * 一次命令是否已被對局接受的紀錄。呼叫端建立後傳給 [GameFlowCoordinator.dispatch] 或 [GameFlowCoordinator.dispatchOnBehalf]，
 * 命令丟出例外或被取消之後仍可從這裡讀到結果。
 *
 * - 主命令（命令本身，不含之後的系統銜接）第一筆改變這個場地對局的交易採用時，在交易鎖內設定 [applied]。
 * - 主命令回傳成功時，在任何後續處理開始之前設定 [succeeded]，包括沒有改變對局的合法成功，例如規則選擇視窗未收齊時重送相同的提交。
 * - 設定之後不會清除。
 * - 同一份紀錄只能用於一次呼叫。
 */
@OptIn(ExperimentalAtomicApi::class)
class CommandAdoption {
    /** 是否已用於一次呼叫。 */
    private val claimed = AtomicBoolean(false)

    /** 主命令是否已有改變對局的交易被採用。 */
    @Volatile
    var applied: Boolean = false
        private set

    /** 主命令是否已回傳成功。 */
    @Volatile
    var succeeded: Boolean = false
        private set

    /** 主命令的結果。主命令還沒回傳時為 null。 */
    @Volatile
    internal var mainOutcome: Outcome<Unit, GameError>? = null
        private set

    /** 對局是否已接受這個命令：已有生效的寫入，或主命令已回傳成功。 */
    val accepted: Boolean get() = applied || succeeded

    /**
     * 宣告這份紀錄用於一次呼叫。
     *
     * @throws IllegalStateException 已用於另一次呼叫。
     */
    internal fun claim() {
        check(claimed.compareAndSet(expectedValue = false, newValue = true)) { "A command adoption record is used for one call only" }
    }

    /** 記下主命令有一筆改變對局的交易已被採用。在交易鎖內同步呼叫。 */
    internal fun markApplied() {
        applied = true
    }

    /**
     * 記下主命令的結果。
     *
     * @param outcome 主命令的結果。
     */
    internal fun recordMainOutcome(outcome: Outcome<Unit, GameError>) {
        mainOutcome = outcome
        if (outcome is Outcome.Success) succeeded = true
    }
}
