package com.doublemoon1119.mahjongcraft.flow.server.observer

import kotlin.uuid.Uuid

/** 要求觀察者推送對某位觀察者重送他目前看得到的完整內容。 */
fun interface ObserverResendRequester {
    /**
     * 要求下一次推送時對這位觀察者重送完整內容，即使內容與上次相同。
     *
     * @param observerId 要重送的觀察者。
     */
    fun requestResend(observerId: Uuid)
}
