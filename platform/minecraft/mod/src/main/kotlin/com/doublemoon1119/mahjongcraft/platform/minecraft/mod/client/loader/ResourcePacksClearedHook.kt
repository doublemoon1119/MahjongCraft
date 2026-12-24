package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import java.util.concurrent.CopyOnWriteArrayList

/**
 * 資源載入失敗，原版關閉玩家的資源包、把空的清單存檔並開始再載入一次的時間點。
 *
 * 原版與各載入器都沒有這個時間點的事件，由共用的 `MinecraftResourcePacksMixin` 呼叫 [fire]。
 */
object ResourcePacksClearedHook {
    /** 資源包被關閉時的監聽器。 */
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    /**
     * 登記資源包被關閉時的處理。
     *
     * @param listener 在用戶端主執行緒執行的處理。
     */
    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    /** 通知玩家的資源包已被關閉。只由 `MinecraftResourcePacksMixin` 呼叫。 */
    @JvmStatic
    fun fire() {
        listeners.forEach { it() }
    }
}
