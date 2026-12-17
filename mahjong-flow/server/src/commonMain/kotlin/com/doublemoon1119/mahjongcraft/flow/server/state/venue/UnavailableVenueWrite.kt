package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate

/** 場地不可用時仍可寫入的操作，見 [AuthoritativeStateUpdate.unavailableVenueWrite]。 */
enum class UnavailableVenueWrite {
    /** 中止對局。 */
    ABORT,

    /** 依清理政策移除房間或對局。 */
    CLEANUP,

    /** 把暫停時的決策剩餘時間寫回對局，不授予代打。 */
    TIMER_WRITEBACK,

    /** 離線暫停的累計，以及離線過久時的中止。 */
    OFFLINE_PAUSE,
}
