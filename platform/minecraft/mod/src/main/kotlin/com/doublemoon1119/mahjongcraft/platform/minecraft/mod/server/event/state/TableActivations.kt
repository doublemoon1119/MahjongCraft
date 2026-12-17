package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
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

    /**
     * 場地目前這次重建蓋在受管理實體上的標記。實體的標記與它不同時，實體屬於另一次重建或另一次執行期，見
     * [com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.LoadedManagedEntities]。
     *
     * @param venueId 場地。
     * @return 以 [STAMP_PREFIX] 開頭的標記。場地不可用時為 null。
     */
    fun stamp(venueId: Uuid): String? = current(venueId)?.let { "$STAMP_PREFIX$it" }

    /**
     * 現在生成的受管理實體要蓋的標記：場地正在重建時是這次重建的標記，否則同 [stamp]。
     *
     * @param venueId 場地。
     * @return 以 [STAMP_PREFIX] 開頭的標記。場地不可用且不在重建中時為 null。
     */
    fun spawnStamp(venueId: Uuid): String? = stamp(venueId)

    companion object {
        /** 重建標記的前綴。 */
        const val STAMP_PREFIX = "mahjongcraft.activation/"

        /** 不追蹤重建：每個場地一律可用且識別碼不變。 */
        val UNTRACKED: TableActivations = TableActivations { 0L }
    }
}
