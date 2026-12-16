package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents

/**
 * 計算用戶端開始繪製世界的幀數，讓步驟能等到下一次世界繪製開始，見 [AutotestContext.waitForWorldRenderStart]；
 * 也把世界繪製的開始與結束交給目前的 [observer]。只在用戶端主執行緒存取。
 */
internal object AutotestRenderFrames {
    /** 登記以來開始繪製世界的次數。 */
    var started: Long = 0
        private set

    /** 世界繪製開始與結束時通知的觀察。沒有時為 null。 */
    var observer: AutotestWorldPassObserver? = null

    /**
     * 登記世界繪製開始與結束的事件。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart {
            started++
            observer?.passStarted()
        }
        events.onWorldRenderFinished { observer?.passFinished() }
    }
}

/** 收到一次世界繪製的開始與結束。在用戶端主執行緒呼叫。 */
internal interface AutotestWorldPassObserver {
    /** 世界繪製開始，見 [ClientEvents.onWorldRenderStart]。 */
    fun passStarted()

    /** 世界繪製結束，見 [ClientEvents.onWorldRenderFinished]。 */
    fun passFinished()
}
