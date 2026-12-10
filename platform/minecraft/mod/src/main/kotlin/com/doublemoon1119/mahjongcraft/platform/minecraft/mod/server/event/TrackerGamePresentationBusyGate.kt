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

    override fun isBusyFor(gameId: Uuid, matchId: Uuid): Boolean = tracker.isBusyFor(gameId, matchId)

    /** 只排除 [reservation] 背後的那張 lease；不是 [PendingLeaseReservation] 的預備沒有 lease，照 [isBusy]。 */
    override fun isBusyExcluding(gameId: Uuid, reservation: PresentationReservation): Boolean = tracker.isBusy(gameId, excluding = (reservation as? PendingLeaseReservation)?.lease)

    override fun isPresentingContinuingWin(gameId: Uuid): Boolean = tracker.isPresentingContinuingWin(gameId)
}
