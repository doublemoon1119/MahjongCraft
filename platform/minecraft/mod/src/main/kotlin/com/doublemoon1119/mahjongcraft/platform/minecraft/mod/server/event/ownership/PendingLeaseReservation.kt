package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TrackerGamePresentationBusyGate

/**
 * 以一張待執行 lease 實作的呈現預備。釋放時完成 lease；忙碌查詢以它排除這張 lease，見 [TrackerGamePresentationBusyGate.isBusyFor]。
 *
 * @property lease 預備持有的 lease。
 */
class PendingLeaseReservation(val lease: TablePresentationBusyTracker.PendingLease) : PresentationReservation {
    override fun release() {
        lease.complete()
    }
}
