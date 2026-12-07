package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ClientEvents

/**
 * 計算用戶端開始繪製世界的幀數，讓步驟能等到下一幀，見 [AutotestContext.waitForRenderedFrame]。只在用戶端主執行緒存取。
 */
internal object AutotestRenderFrames {
    /** 登記以來開始繪製世界的幀數。 */
    var started: Long = 0
        private set

    /**
     * 登記世界繪製開始的事件。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart { started++ }
    }
}
