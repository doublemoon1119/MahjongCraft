package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy

import net.minecraft.server.MinecraftServer

/** 以伺服器找出擁有它的存檔，重新發布一個實體的牌桌忙碌時段。整個遊戲程序共用，不保存任何存檔的物件。 */
fun interface TableBusySourceRefresher {
    /**
     * 重新發布實體目前的時段。伺服器沒有存檔，或存檔沒有登記這個實體時不做任何事。
     *
     * @param server 實體所在的伺服器。
     * @param source 狀態剛改變的實體。
     */
    fun refresh(server: MinecraftServer, source: TableBusySource)
}
