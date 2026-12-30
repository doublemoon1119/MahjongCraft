package com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent

/** 對局數據更新事件的訂閱者。 */
fun interface PlayerStatisticsUpdatedListener {
    /**
     * 處理一位玩家的對局數據更新。
     *
     * @param event 對局數據更新事件。
     * @param context 事件產生時的情境。這個事件不屬於某一張桌子，[GameEventContext.tableLocation] 一律為 `null`。
     */
    fun onPlayerStatisticsUpdated(event: PlayerStatisticsUpdatedEvent, context: GameEventContext)
}
