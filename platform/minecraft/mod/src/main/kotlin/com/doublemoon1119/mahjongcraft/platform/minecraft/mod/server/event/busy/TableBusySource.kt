package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

import kotlin.uuid.Uuid

/**
 * 會讓牌桌忙碌的世界物件，例如播放中的牌與骰子。
 *
 * 狀態改變時由物件自己通知註冊表重新讀取，註冊表只接受目前登記中的這個實例。
 */
interface TableBusySource {
    /** 物件所屬的牌桌。不屬於任何牌桌時為 null。 */
    val busyTableId: Uuid?

    /**
     * 物件目前讓所屬牌桌忙碌的時段。
     *
     * @param dimensionId 物件所在維度的識別碼。
     * @return 目前的時段。不讓牌桌忙碌時為空。
     */
    fun busyContributions(dimensionId: String): List<TableBusyContribution>
}
