package com.doublemoon1119.mahjongcraft.flow.common.observer.model

/** 送出一筆結果的結果。 */
sealed interface ObserverResultSendOutcome {
    /**
     * 這筆結果已處理完，不再送。
     *
     * - 一般情況：已排出這筆結果的所有封包。
     * - 只要有一個需要的頻道收件端不能收，這筆結果的封包一個都不送，同樣算處理完。
     * - 本體的原生送出已呼叫但丟錯時無法判斷是否排入，同樣算處理完，避免重送。
     *
     * @property packets 呼叫過原生送出的封包數，包含一起補送的名稱描述與丟錯的那一個。
     */
    data class Sent(val packets: Int) : ObserverResultSendOutcome {
        init {
            require(packets >= 0) { "Packet count must not be negative" }
        }
    }

    /**
     * 暫時無法送出，例如場地正在移除、玩家暫時不在伺服器上，或本體之前的封包送出時丟錯。稍後重試同一筆。
     *
     * @property packets 呼叫過原生送出的封包數，包含丟錯的那一個。
     * @property failure 建立或送出本體之前的封包時丟出、已記錄的錯誤。因為其他原因延後時為 null。
     */
    data class Deferred(val packets: Int, val failure: Throwable? = null) : ObserverResultSendOutcome {
        init {
            require(packets >= 0) { "Packet count must not be negative" }
        }
    }

    /** 這次剩下的封包數不夠排出整筆，一個都沒送。封包數足夠時重試同一筆。 */
    data object BudgetShort : ObserverResultSendOutcome

    /** 這筆結果永遠無法送到這條連線，例如內容超過線路上限或場地來源已換成別的。越過這一筆。 */
    data object Skipped : ObserverResultSendOutcome
}
