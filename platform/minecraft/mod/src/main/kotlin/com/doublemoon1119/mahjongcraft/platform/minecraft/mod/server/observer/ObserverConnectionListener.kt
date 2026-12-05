package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

/** 玩家目前連線的變化。所有方法都在伺服器主執行緒呼叫，不掛起。 */
interface ObserverConnectionListener {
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
