package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import kotlin.uuid.Uuid

/**
 * [GamePresentationBusyGate] 的 Minecraft 實作，直接查詢 [TablePresentationBusyTracker]。
 *
 * @property tracker 查詢牌桌呈現狀態的追蹤器。
 */
class TrackerGamePresentationBusyGate(private val tracker: TablePresentationBusyTracker) : GamePresentationBusyGate {
    override fun isBusy(gameId: Uuid): Boolean = tracker.isBusy(gameId)

    /** 只排除 [excluding] 背後的那張 lease；不是 [PendingLeaseReservation] 的預備沒有 lease，每張都算。 */
    override fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = tracker.isBusyFor(gameId, matchId, excluding = (excluding as? PendingLeaseReservation)?.lease)

    /** 整桌忙碌與中途和牌從同一份快照判斷，見 [TablePresentationBusyTracker.isProgressionBusyFor]。lease 的排除同 [isBusyFor]。 */
    override fun isProgressionBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = tracker.isProgressionBusyFor(gameId, matchId, excluding = (excluding as? PendingLeaseReservation)?.lease)

    override fun isPresentingContinuingWin(gameId: Uuid): Boolean = tracker.isPresentingContinuingWin(gameId)
}
