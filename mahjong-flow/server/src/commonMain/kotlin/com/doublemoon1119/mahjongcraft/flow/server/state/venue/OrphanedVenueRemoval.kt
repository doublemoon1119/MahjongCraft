package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.releaseRemovedVenueMemberships
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.removeOrphanedVenue
import kotlin.uuid.Uuid

/** [removeOrphanedVenue] 的結果。 */
sealed interface OrphanedVenueRemoval {
    /** 來源已被取代，沒有修改。 */
    data object Stale : OrphanedVenueRemoval

    /** 場地沒有房間也沒有對局。 */
    data object Empty : OrphanedVenueRemoval

    /** 依移除範圍保留了房間或對局。 */
    data object Retained : OrphanedVenueRemoval

    /**
     * 移除了房間或對局。
     *
     * @property game 移除的是對局時為 true，是房間時為 false。
     * @property playerIds 移除的房間或對局中的玩家，之後要釋放他們的場地歸屬，見 [releaseRemovedVenueMemberships]。
     * @property humanPlayerIds 其中的真人。
     */
    data class Removed(val game: Boolean, val playerIds: Set<Uuid>, val humanPlayerIds: Set<Uuid>) : OrphanedVenueRemoval
}
