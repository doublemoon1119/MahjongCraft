package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import net.minecraft.server.MinecraftServer

/** 找出目前開啟中的存檔。 */
@MahjongCraftPlatformApi
interface OpenWorlds {
    /**
     * 找出屬於伺服器、而且收某一種入口的存檔。
     *
     * @param server 伺服器。
     * @param kind 入口種類。
     * @return 找到的存檔；沒有開啟、不屬於這個伺服器或不收這種入口時為 null。
     */
    fun find(server: MinecraftServer, kind: WorldEntryKind): OpenWorld?

    /**
     * 找出屬於伺服器的存檔，不看入口階段。
     *
     * @param server 伺服器。
     * @return 找到的存檔；沒有開啟或不屬於這個伺服器時為 null。
     */
    fun findOwnedBy(server: MinecraftServer): OpenWorld?
}
