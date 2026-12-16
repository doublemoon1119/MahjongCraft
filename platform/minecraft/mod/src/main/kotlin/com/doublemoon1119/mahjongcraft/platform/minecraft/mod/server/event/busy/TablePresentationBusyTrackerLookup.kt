package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

import net.minecraft.server.MinecraftServer

/**
 * 以伺服器找出擁有它的存檔的牌桌呈現忙碌狀態。整個遊戲程序共用，不保存任何存檔的物件。
 */
fun interface TablePresentationBusyTrackerLookup {
    /**
     * @param server 實體所在的伺服器。
     * @return 忙碌狀態；這個伺服器沒有執行環境時為 null。
     */
    fun find(server: MinecraftServer): TablePresentationBusyTracker?
}
