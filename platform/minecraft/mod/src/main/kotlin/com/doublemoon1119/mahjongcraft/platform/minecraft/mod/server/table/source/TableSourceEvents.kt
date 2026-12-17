package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import net.minecraft.server.MinecraftServer

/** 桌子登記與確認消失的通知，見 [TableSourceService]。都在伺服器主執行緒呼叫。 */
interface TableSourceEvents {
    /**
     * 桌子以 [entry] 登記之後呼叫。
     *
     * @param server 目前的伺服器。
     * @param entry 登記後的位置項目。
     */
    fun onRegistered(server: MinecraftServer, entry: TableLocationEntry)

    /**
     * 桌子在 [entry] 確認消失之後呼叫。
     *
     * @param entry 消失時的位置項目。
     */
    fun onLost(entry: TableLocationEntry)

    /**
     * 桌子來源是否以 [entry] 追蹤這張桌子（不論可用、等待重建或已消失）。
     *
     * @param entry 位置項目。
     * @return 追蹤中時為 true。
     */
    fun tracks(entry: TableLocationEntry): Boolean

    companion object {
        /** 不做任何事。 */
        val NONE: TableSourceEvents = object : TableSourceEvents {
            override fun onRegistered(server: MinecraftServer, entry: TableLocationEntry) = Unit

            override fun onLost(entry: TableLocationEntry) = Unit

            override fun tracks(entry: TableLocationEntry): Boolean = true
        }
    }
}
