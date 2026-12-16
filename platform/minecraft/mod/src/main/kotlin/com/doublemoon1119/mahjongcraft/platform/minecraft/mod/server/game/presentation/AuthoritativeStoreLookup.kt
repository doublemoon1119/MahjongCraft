package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import net.minecraft.server.MinecraftServer

/**
 * 以伺服器找出擁有它的存檔的權威狀態。整個遊戲程序共用，不保存任何存檔的物件。
 */
fun interface AuthoritativeStoreLookup {
    /**
     * @param server 擷取的伺服器。
     * @return 權威狀態；這個伺服器沒有執行環境時為 null。
     */
    fun find(server: MinecraftServer): AuthoritativeStateStore?
}
