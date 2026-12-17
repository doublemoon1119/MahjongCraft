package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/** 依桌子位置索引記下的位置，清除桌子在世界中留下的暫時呈現，並處理桌子的表演識別碼。 */
fun interface LocatedTablePresentationClearer {
    /**
     * 清除 [tableId] 在 [location] 附近的暫時呈現。
     *
     * @param server 桌子所在的伺服器。
     * @param tableId 桌子 UUID。
     * @param location 位置索引記下的桌子位置。
     * @param tableGone 桌子已確定消失：移除全部表演識別碼。否則只修剪不屬於場地目前場次的識別碼。
     */
    fun clear(server: MinecraftServer, tableId: Uuid, location: TableLocation, tableGone: Boolean)
}
