package com.doublemoon1119.mahjongcraft.flow.common.observer.model

/** 送出一筆結果的結果。 */
sealed interface ObserverResultSendOutcome {
    /**
     * 已排出這筆結果的所有封包。
     *
     * @property packets 排出的封包數，包含一起補送的名稱描述。
     */
    data class Sent(val packets: Int) : ObserverResultSendOutcome {
        init {
            require(packets > 0) { "A sent result must use at least one packet" }
        }
    }

    /** 暫時無法送出，例如封包額度不夠或場地正在移除。稍後重試同一筆。 */
    data object Deferred : ObserverResultSendOutcome

    /** 這筆結果永遠無法送到這條連線，例如內容超過線路上限或場地來源已換成別的。越過這一筆。 */
    data object Skipped : ObserverResultSendOutcome
}
