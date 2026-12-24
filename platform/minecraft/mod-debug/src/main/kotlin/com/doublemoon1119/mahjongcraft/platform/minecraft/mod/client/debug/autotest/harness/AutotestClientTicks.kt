package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents

/** 計算用戶端跑完的刻數，供等待的上限使用，見 [AutotestContext.waitUntil]。只在用戶端主執行緒存取。 */
internal object AutotestClientTicks {
    /** 登記以來跑完的刻數。 */
    var completed: Long = 0
        private set

    /**
     * 登記用戶端刻結束的事件。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onClientTickEnd { completed++ }
    }
}
