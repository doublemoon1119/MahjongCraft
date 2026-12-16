package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/** 推進對局的寫入遇到呈現忙碌而延後。只在 [whenPresentationIdle] 的呼叫端攔下，不外流。 */
internal class PresentationBusyDeferredException : RuntimeException("The venue is presenting; the progression write is deferred")

/**
 * 推進對局的寫入守門：一段流程第一次改變這個場地的對局之前，每一筆寫入都要在呈現閒置時發生。
 *
 * - 在權威交易內、執行修改區塊之前，以交易讀到的對局檢查；忙碌時丟出 [PresentationBusyDeferredException]，這筆寫入不生效。
 * - 核對排除這筆寫入自己的預備（[OwnedPresentationReservation]），其他預備照算。
 * - 第一次改變對局之後的寫入不再檢查：同一段流程接著做的寫入（例如結算之後開啟局末決策）照舊不等它自己排入的呈現。
 *
 * 只在單一協程內依序使用。
 *
 * @property venueId 受守門的場地。
 * @property isBusy 以交易讀到的對局與這筆寫入自己的預備（沒有時為 null）判斷是否要延後。在交易內呼叫，必須快、不可掛起、
 *   不得讀寫權威狀態。
 */
internal class PresentationIdleGuard(
    val venueId: Uuid,
    private val isBusy: (game: Game, owned: PresentationReservation?) -> Boolean,
) : AbstractCoroutineContextElement(Key) {
    /** 這段流程的寫入是否已改變這個場地的對局。 */
    private var changedGame = false

    /**
     * 在權威交易內、執行修改區塊之前檢查這次寫入。
     *
     * @param current 交易讀到的對局。場地沒有對局時為 null，不檢查。
     * @param owned 這筆寫入自己的預備。
     * @throws PresentationBusyDeferredException 呈現忙碌。
     */
    fun checkBeforeWrite(current: Game?, owned: PresentationReservation?) {
        if (changedGame || current == null) return
        if (isBusy(current, owned)) throw PresentationBusyDeferredException()
    }

    /**
     * 記下這段流程的一筆交易已改變這個場地的對局。
     *
     * @param receipt 交易的回執。其他場地與只記錄牌山已摸完的回執不算。
     */
    fun onCommitted(receipt: VenueCommitReceipt) {
        if (receipt.venueId == venueId && receipt.kind == VenueWriteKind.REGULAR) changedGame = true
    }

    /** 在協程情境中查詢 [PresentationIdleGuard] 的 key。 */
    companion object Key : CoroutineContext.Key<PresentationIdleGuard>
}

/**
 * 在權威交易內，依目前協程的 [PresentationIdleGuard] 檢查 [venueId] 這筆寫入。沒有守門時不做任何事。
 *
 * @param venueId 即將寫入的場地。
 * @param current 交易讀到的對局。
 * @throws PresentationBusyDeferredException 呈現忙碌。
 */
internal suspend fun checkPresentationIdle(venueId: Uuid, current: Game?) {
    val guard = currentCoroutineContext()[PresentationIdleGuard]?.takeIf { it.venueId == venueId } ?: return
    guard.checkBeforeWrite(current, ownedPresentationReservationFor(venueId))
}

/**
 * 在 [PresentationIdleGuard] 守門下執行推進對局的流程 [block]。
 *
 * @param T 結果型別。
 * @param venueId 受守門的場地。
 * @param isBusy 見 [PresentationIdleGuard.isBusy]。
 * @param block 流程。
 * @return [block] 的結果。
 * @throws PresentationBusyDeferredException 第一次改變對局之前的一筆寫入遇到呈現忙碌；之前的寫入都沒有改變對局。
 */
internal suspend fun <T> whenPresentationIdle(
    venueId: Uuid,
    isBusy: (game: Game, owned: PresentationReservation?) -> Boolean,
    block: suspend () -> T,
): T {
    val guard = PresentationIdleGuard(venueId, isBusy)
    return collectingCommitReceipts(onReceipt = guard::onCommitted) { withContext(guard) { block() } }
}
