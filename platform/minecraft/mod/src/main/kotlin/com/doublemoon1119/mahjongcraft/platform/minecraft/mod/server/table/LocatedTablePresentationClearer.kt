package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/** 依桌子位置索引記下的位置，清除桌子在世界中留下的暫時呈現，並讓桌子目前的表演識別碼無效。 */
fun interface LocatedTablePresentationClearer {
    /**
     * 清除 [tableId] 在 [location] 附近的暫時呈現。
     *
     * @param server 桌子所在的伺服器。
     * @param tableId 桌子 UUID。
     * @param location 位置索引記下的桌子位置。
     */
    fun clear(server: MinecraftServer, tableId: Uuid, location: TableLocation)
}
