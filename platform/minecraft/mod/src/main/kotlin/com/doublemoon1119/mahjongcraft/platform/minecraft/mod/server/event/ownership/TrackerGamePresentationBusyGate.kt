package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import kotlin.uuid.Uuid

/**
 * [GamePresentationBusyGate] 的 Minecraft 實作，直接查詢 [TablePresentationBusyTracker]。
 *
 * 場地的桌子不可用（不見了或還在等待重建）時一律回報忙碌，見 [TableActivations]：決策計時因此暫停並寫回剩餘時間，
 * 不認領逾時，自動推進也等到桌子重建之後。
 *
 * @property tracker 查詢牌桌呈現狀態的追蹤器。
 * @property activations 場地目前的重建識別碼；null 表示桌子不可用。
 */
class TrackerGamePresentationBusyGate(
    private val tracker: TablePresentationBusyTracker,
    private val activations: TableActivations,
) : GamePresentationBusyGate {
    override fun isBusy(gameId: Uuid): Boolean = isUnavailable(gameId) || tracker.isBusy(gameId)

    /** 只排除 [excluding] 背後的那張 lease；不是 [PendingLeaseReservation] 的預備沒有 lease，每張都算。 */
    override fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = isUnavailable(gameId) || tracker.isBusyFor(gameId, matchId, excluding = (excluding as? PendingLeaseReservation)?.lease)

    /** 整桌忙碌與中途和牌從同一份快照判斷，見 [TablePresentationBusyTracker.isProgressionBusyFor]。lease 的排除同 [isBusyFor]。 */
    override fun isProgressionBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = isUnavailable(gameId) || tracker.isProgressionBusyFor(gameId, matchId, excluding = (excluding as? PendingLeaseReservation)?.lease)

    override fun isPresentingContinuingWin(gameId: Uuid): Boolean = tracker.isPresentingContinuingWin(gameId)

    /**
     * 場地的桌子是否不可用。
     *
     * @param gameId 場地。
     * @return 不可用時為 true。
     */
    private fun isUnavailable(gameId: Uuid): Boolean = activations.current(gameId) == null
}
