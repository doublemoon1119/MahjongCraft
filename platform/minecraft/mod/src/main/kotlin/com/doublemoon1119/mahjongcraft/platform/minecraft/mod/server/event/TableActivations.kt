package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import kotlin.uuid.Uuid

/** 場地桌面目前以哪一次重建為準，見 [TablePresentationOwnership]。 */
fun interface TableActivations {
    /**
     * 場地目前的重建識別碼。
     *
     * @param venueId 場地。
     * @return 場地可用時的識別碼；不可用時為 null。
     */
    fun current(venueId: Uuid): Long?

    companion object {
        /** 不追蹤重建：每個場地一律可用且識別碼不變。 */
        val UNTRACKED: TableActivations = TableActivations { 0L }
    }
}
