package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

/**
 * 各場地目前的開局控制，以及控制之間的取代與義務轉移。
 *
 * - 每個場地最多一個目前的控制。新的開局取代它時，新控制繼承它自己發布的資源與它尚未履行的義務，
 *   所以中間的開局在重設前就被取代時，更早的資源不會遺失。
 * - 失效（中止、回房）的控制留在場地上但不再被視為目前的開局，下一個開局照樣繼承它的義務。
 * - 資源發布、義務加入與取代都在同一把鎖內，所以取代時取出的清單是完整的。
 * - 一個伺服器 session 一份；session 結束時清空。
 */
class OpeningControls {
    /** 控制鎖。 */
    private val lock = Any()

    /** 各場地目前的控制。 */
    private val byVenue = HashMap<Uuid, OpeningControl>()

    /** 下一個控制的識別碼。 */
    private var nextControlId = 1L

    /** 擲骰呈現序號的來源，在 session 內遞增。 */
    private val nextRollSequence = AtomicLong()

    /**
     * 取得同一個開局的控制，沒有時建立並取代場地上前一個控制。只由開局的第一個項目（座位或牌牆）在加入時呼叫。
     *
     * - 要建立新控制時，先以 [isLatest] 確認這個開局仍是場地權威狀態中的開局。較晚才送達的舊開局不會取代較新的控制。
     *
     * @param venueId 場地。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param isLatest 這個開局是否仍是場地權威狀態中的開局。
     * @return 這個開局的控制。要建立新控制但開局已不是最新時為 null。
     */
    internal fun joinOrInstall(venueId: Uuid, matchId: Uuid, openingGeneration: Long, isLatest: () -> Boolean): OpeningControl? = synchronized(lock) {
        val previous = byVenue[venueId]
        if (previous != null && !previous.invalidated && previous.matchId == matchId && previous.openingGeneration == openingGeneration) {
            return previous
        }
        if (!isLatest()) return null
        check(nextControlId < Long.MAX_VALUE) { "Opening control identifiers exhausted" }
        val control = OpeningControl(venueId, matchId, openingGeneration, nextControlId++)
        if (previous != null) {
            previous.superseded = true
            control.inherited += previous.ownResources
            control.inherited += previous.inherited
            previous.ownResources.clear()
            previous.inherited.clear()
        }
        byVenue[venueId] = control
        control
    }

    /**
     * 場地上屬於確切開局、仍有效的控制。
     *
     * @param venueId 場地。
     * @param matchId 查詢者所屬場次。
     * @param openingGeneration 查詢者所屬的開局世代。
     * @return 控制。沒有、屬於別的開局或已失效時為 null。
     */
    internal fun find(venueId: Uuid, matchId: Uuid, openingGeneration: Long): OpeningControl? = synchronized(lock) {
        byVenue[venueId]?.takeIf { it.matchId == matchId && it.openingGeneration == openingGeneration && !it.invalidated }
    }

    /**
     * [control] 是否仍是場地目前的開局：沒有被取代也沒有失效。
     *
     * @param control 查詢的控制。
     * @return 仍是目前的開局時為 true。
     */
    internal fun isCurrent(control: OpeningControl): Boolean = synchronized(lock) { isCurrentLocked(control) }

    /**
     * 記錄 [control] 的一個座位、牌牆或擲骰項目已被接受。在加入的準備階段呼叫。
     *
     * @param control 開局控制。
     * @param update 在鎖內修改控制的欄位。
     */
    internal fun admit(control: OpeningControl, update: OpeningControl.() -> Unit) {
        synchronized(lock) { control.update() }
    }

    /**
     * 發布 [control] 自己的一份資源。控制已被取代或失效時不發布，由呼叫者當場釋放。
     *
     * @param control 開局控制。
     * @param resource 釋放這份資源的義務。
     * @return 已發布時為 true。
     */
    internal fun publishResource(control: OpeningControl, resource: RetirementObligation): Boolean = synchronized(lock) {
        if (!isCurrentLocked(control)) return false
        control.ownResources += resource
        true
    }

    /**
     * 把換場重設記為 [control] 的義務。控制已不是目前的開局時不加入。
     *
     * @param control 開局控制。
     * @param obligation 換場重設。
     * @return 已加入時為 true；之後才可以推進桌子的場次。
     */
    internal fun addObligation(control: OpeningControl, obligation: RetirementObligation): Boolean = synchronized(lock) {
        if (!isCurrentLocked(control)) return false
        control.inherited += obligation
        true
    }

    /**
     * [control] 目前要履行的義務。
     *
     * @param control 開局控制。
     * @return 義務清單的複本。
     */
    internal fun obligations(control: OpeningControl): List<RetirementObligation> = synchronized(lock) { control.inherited.toList() }

    /**
     * 移除已履行的義務或已釋放的資源。已隨取代轉移的不受影響。
     *
     * @param control 開局控制。
     * @param obligation 已履行的義務。
     */
    internal fun remove(control: OpeningControl, obligation: RetirementObligation) {
        synchronized(lock) {
            control.inherited.remove(obligation)
            control.ownResources.remove(obligation)
        }
    }

    /**
     * 標記重設完成：繼承的義務都已履行。還有義務沒有履行時不標記。
     *
     * @param control 開局控制。
     * @return 已標記時為 true。
     */
    internal fun markResetDone(control: OpeningControl): Boolean = synchronized(lock) {
        if (control.inherited.isNotEmpty()) return false
        control.resetDone = true
        true
    }

    /**
     * 牌牆把預約放入擲骰的槽。
     *
     * @param control 開局控制。
     * @param release 釋放預約的義務。
     * @return 已放入時為 true；槽已關閉時為 false，由牌牆自己釋放。
     */
    internal fun fillReservation(control: OpeningControl, release: RetirementObligation): Boolean = synchronized(lock) {
        if (control.reservation != ReservationSlot.Empty) return false
        control.reservation = ReservationSlot.Filled(release)
        true
    }

    /**
     * 關閉預約槽，取出其中的預約。之後牌牆放入的預約由牌牆自己釋放。
     *
     * @param control 開局控制。
     * @return 槽中的預約。沒有時為 null。
     */
    internal fun closeReservation(control: OpeningControl): RetirementObligation? = synchronized(lock) {
        val slot = control.reservation
        control.reservation = ReservationSlot.Closed
        (slot as? ReservationSlot.Filled)?.release
    }

    /**
     * 發牌項目被認領：把它的完成結果設為控制目前的發牌屏障。
     *
     * @param control 開局控制。
     * @param completion 發牌項目結算時完成的結果。
     */
    internal fun publishDealBarrier(control: OpeningControl, completion: CompletableDeferred<Unit>) {
        synchronized(lock) { control.dealBarrier = completion }
    }

    /**
     * 確切開局目前的發牌屏障。
     *
     * @param venueId 場地。
     * @param matchId 查詢者所屬場次。
     * @param openingGeneration 查詢者所屬的開局世代。
     * @return 最近被認領的發牌項目的完成結果。沒有時為 null。
     */
    internal fun dealBarrier(venueId: Uuid, matchId: Uuid, openingGeneration: Long): CompletableDeferred<Unit>? = synchronized(lock) {
        byVenue[venueId]?.takeIf { it.matchId == matchId && it.openingGeneration == openingGeneration }?.dealBarrier
    }

    /**
     * 開局 [rollIndex] 這次擲骰的呈現序號，同一次擲骰沿用同一個序號。
     *
     * @param control 開局控制。
     * @param rollIndex 擲骰在開局中的順序。
     * @return 呈現序號。
     */
    internal fun rollSequence(control: OpeningControl, rollIndex: Int): Long = control.rollSequences.computeIfAbsent(rollIndex) { nextRollSequence.getAndIncrement() }

    /**
     * 讓場地目前的控制失效。它留在場地上，下一個開局取代它時照樣繼承它的資源與義務。
     *
     * @param venueId 場地。
     * @param matchId 只在控制屬於這一場時失效。null 時不論場次。
     */
    fun invalidate(venueId: Uuid, matchId: Uuid?) {
        synchronized(lock) {
            val control = byVenue[venueId] ?: return
            if (matchId != null && control.matchId != matchId) return
            control.invalidated = true
        }
    }

    /**
     * 讓 [control] 失效，只在它仍是場地目前的開局時。
     *
     * @param control 加入時擷取的控制。
     */
    internal fun invalidate(control: OpeningControl) {
        synchronized(lock) { if (isCurrentLocked(control)) control.invalidated = true }
    }

    /**
     * 場地目前的開局在 [matchId] 這一場時，它的牌牆狀態。供開發工具唯讀觀察，不影響任何項目。
     *
     * @param venueId 場地。
     * @param matchId 查詢的場次。
     * @return 牌牆狀態。場地沒有控制或目前的控制屬於別場時為 null。
     */
    fun wallState(venueId: Uuid, matchId: Uuid): OpeningWallState? {
        val control = synchronized(lock) { byVenue[venueId]?.takeIf { it.matchId == matchId } } ?: return null
        if (!control.wall.isCompleted) return OpeningWallState.Pending
        @OptIn(ExperimentalCoroutinesApi::class)
        return when (control.wall.getCompleted()) {
            is WallOutcome.Started -> OpeningWallState.Started
            is WallOutcome.NoWall -> OpeningWallState.NoWall
            is WallOutcome.Failed -> OpeningWallState.Failed
        }
    }

    /** 伺服器 session 結束時清空。 */
    fun clearAll() {
        synchronized(lock) { byVenue.clear() }
    }

    /**
     * 在鎖內判斷 [control] 是否仍是場地目前的開局。
     *
     * @param control 查詢的控制。
     * @return 仍是目前的開局時為 true。
     */
    private fun isCurrentLocked(control: OpeningControl): Boolean = byVenue[control.venueId] === control && !control.superseded && !control.invalidated
}
