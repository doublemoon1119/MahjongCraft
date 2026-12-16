package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection

import kotlin.uuid.Uuid

/** 玩家目前連線的變化。所有方法都在伺服器主執行緒呼叫，不掛起。 */
interface ObserverConnectionListener {
    /**
     * 玩家的新連線即將成為目前的連線。在寫入新連線之前呼叫；登記完成後呼叫 [connected]。
     *
     * @param observerId 玩家。
     */
    fun connecting(observerId: Uuid) = Unit

    /**
     * 連線已成為玩家目前的連線，取代之前的連線。
     *
     * @param connection 新的連線。
     */
    fun connected(connection: MinecraftObserverConnection)

    /**
     * 玩家目前的連線已離線。
     *
     * @param connection 離線的連線。
     */
    fun disconnected(connection: MinecraftObserverConnection)
}
