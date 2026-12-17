package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import kotlin.uuid.Uuid

/**
 * 一次寫入手牌排列紀錄的呈現工作的身分，在工作建立時捕捉。
 *
 * @property ticket 工作建立時的桌子來源。
 * @property loadGeneration 工作建立時的權威狀態載入代數。
 * @property matchId 工作所屬場次。
 * @property openingGeneration 工作所屬的開局世代。
 */
data class HandOrderSource(
    val ticket: TableStateTicket,
    val loadGeneration: Long,
    val matchId: Uuid,
    val openingGeneration: Long,
) {
    /** 工作所屬的桌子。 */
    val venueId: Uuid get() = ticket.tableId
}
