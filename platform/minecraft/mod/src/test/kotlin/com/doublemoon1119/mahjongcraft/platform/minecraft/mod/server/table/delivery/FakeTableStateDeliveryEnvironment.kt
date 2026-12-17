package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.uuid.Uuid

/**
 * 不依賴 Minecraft 世界的桌況交付環境替身。
 *
 * 測試可直接切換 session、桌子來源、位置索引與追蹤中的玩家，重現清理和延遲工作之間的競態。
 *
 * @property locations 測試用的桌子位置索引。
 * @property sessionId 目前 server session 的識別碼。設為 null 代表尚未啟動。
 * @property trackingObserverIds 清理前捕捉到的追蹤玩家。
 */
internal class FakeTableStateDeliveryEnvironment(
    val locations: TableLocationRegistry = TableLocationRegistry(),
    override var sessionId: Uuid? = Uuid.random(),
    var trackingObserverIds: Set<Uuid> = emptySet(),
) : TableStateDeliveryEnvironment {
    override fun locationEntry(tableId: Uuid): TableLocationEntry? = locations.get(tableId)

    override fun trackingObservers(entry: TableLocationEntry): Set<Uuid> = trackingObserverIds

    /** 登記一張測試桌並讓其成為目前來源。 */
    fun addTable(tableId: Uuid): TableLocationEntry = locations.put(tableId, TableLocation("minecraft:overworld", tableId.hashCode(), 64, 0))

    /** 移除目前桌子位置。 */
    fun removeTable(tableId: Uuid) {
        locations.remove(tableId)
    }
}
