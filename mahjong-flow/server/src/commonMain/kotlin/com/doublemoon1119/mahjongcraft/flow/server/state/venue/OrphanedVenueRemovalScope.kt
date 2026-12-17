package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.removeOrphanedVenue

/** 來源已不在的場地要移除的權威內容，見 [removeOrphanedVenue]。 */
enum class OrphanedVenueRemovalScope {
    /** 保留房間與對局。 */
    NONE,

    /** 只移除等待中的房間，保留對局。 */
    WAITING_ROOM,

    /** 移除房間或對局。 */
    ALL,
}
