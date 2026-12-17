package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import net.minecraft.server.MinecraftServer

/**
 * 一個開啟中存檔的入口狀態：所屬伺服器、目前收哪些入口，以及客戶端→伺服器封包的處理。
 *
 * 回覆、封包與指令只需要知道存檔是否仍開啟，不需要存檔的服務，所以依賴這個介面。
 */
@MahjongCraftPlatformApi
interface OpenWorld {
    /** 存檔所屬的伺服器。 */
    val server: MinecraftServer

    /** 存檔目前的入口階段。 */
    val admission: WorldAdmission

    /** 這個存檔的客戶端→伺服器封包處理。 */
    val packets: WorldPacketHandlers

    /**
     * 判斷存檔目前是否收某一種入口。
     *
     * @param kind 入口種類。
     * @return 收這種入口時為 true。
     */
    fun admits(kind: WorldEntryKind): Boolean
}
