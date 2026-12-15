package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

/**
 * 各場地目前的開局控制，以及控制之間的取代與義務轉移。
 *
 * - 每個場地最多一個目前的控制。新的開局取代它時，新控制繼承它自己發布的資源與它尚未履行的義務，
 *   所以中間的開局在重設前就被取代時，更早的資源不會遺失。
 * - 繼承的義務由新開局的牌牆在重設時履行；牌牆沒有做到重設就結束時，在它的結算履行，不等再下一個開局。
 * - 退休（場次被移除、靜態清牆）的控制留在場地上但不再被視為目前的開局。退休當下補上掛起項目在等的結果並履行它的資源與義務，
 *   沒有完成的留給下一個開局繼承，見 [retire]。
 * - 資源發布、義務加入與取代都在同一把鎖內，所以取代時取出的清單是完整的。
 * - 一個伺服器 session 一份；session 結束時清空。
 */
class OpeningControls {
    /** 義務步驟失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(OpeningControls::class)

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
     * @param roundSerial 開局的局。
     * @param isLatest 這個開局是否仍是場地權威狀態中的開局。
     * @return 這個開局的控制。要建立新控制但開局已不是最新時為 null。
     */
    internal fun joinOrInstall(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, isLatest: () -> Boolean): OpeningControl? = synchronized(lock) {
        val previous = byVenue[venueId]
        if (previous != null && !previous.invalidated && previous.isOpening(matchId, openingGeneration, roundSerial)) {
            return previous
        }
        if (!isLatest()) return null
        check(nextControlId < Long.MAX_VALUE) { "Opening control identifiers exhausted" }
        val control = OpeningControl(venueId, matchId, openingGeneration, roundSerial, nextControlId++)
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
     * @param roundSerial 查詢者所屬的局。
     * @return 控制。沒有、屬於別的開局或已退休時為 null。
     */
    internal fun find(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): OpeningControl? = synchronized(lock) {
        byVenue[venueId]?.takeIf { it.isOpening(matchId, openingGeneration, roundSerial) && !it.invalidated }
    }

    /**
     * [control] 是否仍是場地目前的開局：沒有被取代也沒有退休。
     *
     * @param control 查詢的控制。
     * @return 仍是目前的開局時為 true。
     */
    internal fun isCurrent(control: OpeningControl): Boolean = synchronized(lock) { isCurrentLocked(control) }

    /**
     * 記錄 [control] 的一個座位、牌牆、擲骰或發牌項目已被接受。在加入的準備階段呼叫。
     *
     * @param control 開局控制。
     * @param update 在鎖內修改控制的欄位。
     */
    internal fun admit(control: OpeningControl, update: OpeningControl.() -> Unit) {
        synchronized(lock) { control.update() }
    }

    /**
     * 發布 [control] 自己的一份資源。控制已被取代或退休時不發布，由呼叫者當場釋放。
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
        closeReservationLocked(control)
    }

    /**
     * 沒有擲骰或發牌項目被接受時關閉預約槽，例如一批開局項目只接受到牌牆就中斷。有項目被接受時由它結算預約，這裡不動。
     *
     * @param control 開局控制。
     * @return 槽中的預約。已有擲骰或發牌項目、或槽中沒有預約時為 null。
     */
    internal fun closeUnclaimedReservation(control: OpeningControl): RetirementObligation? = synchronized(lock) {
        if (control.diceAdmitted || control.dealAdmitted) null else closeReservationLocked(control)
    }

    /**
     * [closeReservation] 的本體。在控制鎖內呼叫。
     *
     * @param control 開局控制。
     * @return 槽中的預約。沒有時為 null。
     */
    private fun closeReservationLocked(control: OpeningControl): RetirementObligation? {
        val slot = control.reservation
        control.reservation = ReservationSlot.Closed
        return (slot as? ReservationSlot.Filled)?.release
    }

    /**
     * 擲骰項目在擺出一次投擲之前記下它。控制已不是目前的開局時不記，呼叫者不擺骰子。
     *
     * - 第一次記錄時一併發布 [diceResource]（清除這個開局的骰子），所以沒有桌中央預約的開局也會清除骰子。
     *
     * @param control 開局控制。
     * @param roll 這次投擲。
     * @param diceResource 建立清除這個開局骰子的資源。
     * @return 已記下時為 true。
     */
    internal fun recordRoll(control: OpeningControl, roll: RolledDice, diceResource: () -> RetirementObligation): Boolean = synchronized(lock) {
        if (!isCurrentLocked(control)) return false
        if (control.rolledDice.isEmpty()) control.ownResources += diceResource()
        control.rolledDice += roll
        true
    }

    /**
     * [control] 記下的投擲。
     *
     * @param control 開局控制。
     * @return 投擲清單的複本。
     */
    internal fun rolledDice(control: OpeningControl): List<RolledDice> = synchronized(lock) { control.rolledDice.toList() }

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
     * @param roundSerial 查詢者所屬的局。
     * @return 最近被認領的發牌項目的完成結果。沒有時為 null。
     */
    internal fun dealBarrier(venueId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int): CompletableDeferred<Unit>? = synchronized(lock) {
        byVenue[venueId]?.takeIf { it.isOpening(matchId, openingGeneration, roundSerial) }?.dealBarrier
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
     * 在伺服器執行緒履行 [obligation]，全部步驟完成後從 [control] 移除。失敗的步驟只記錄，留待之後的擁有者重試。
     *
     * @param control 目前持有義務的開局控制。
     * @param obligation 要履行的義務。
     * @return 全部步驟都已完成時為 true。
     */
    internal fun fulfil(control: OpeningControl, obligation: RetirementObligation): Boolean {
        val fulfilled = fulfilLogged(control, obligation)
        if (fulfilled) remove(control, obligation)
        return fulfilled
    }

    /**
     * [control] 的牌牆沒有做到重設就結算時，在伺服器執行緒履行它目前持有的繼承義務，不等之後的開局。
     *
     * - 已做過重設時不做事。
     * - 已被取代時它的義務已轉移，沒有東西可履行。
     * - 沒有完成的義務留在 [control] 上，由之後的擁有者重試。
     *
     * @param control 牌牆結算的開局控制。
     */
    internal fun settleWithoutReset(control: OpeningControl) {
        if (control.resetDone) return
        obligations(control).forEach { obligation -> fulfil(control, obligation) }
    }

    /**
     * 場地上的控制，不論是否退休。只在呈現佇列的加入準備或伺服器執行緒呼叫，供確切擷取。
     *
     * @param venueId 場地。
     * @return 控制。場地沒有控制時為 null。
     */
    internal fun current(venueId: Uuid): OpeningControl? = synchronized(lock) { byVenue[venueId] }

    /**
     * 退休 [control]：中止、回房或靜態清牆時，結束這個開局並當場清理它留下的東西。只在伺服器執行緒呼叫。
     *
     * - 控制已被新開局取代時不做任何事：它的資源與義務已轉移給新控制。
     * - 控制鎖內標成已退休、關閉桌中央預約槽，取出自己的資源（依發布的相反順序）與繼承的義務。已退休的控制可再退休，
     *   只處理還留在控制上的。
     * - 補上掛起項目在等的結果：座位取消、牌牆失敗、擲骰失敗（已有結果的不變）。等待者醒來後確認開局已不是目前的開局而放棄。
     * - 依序履行取出的資源與義務，各步驟隔離失敗。沒有完成的放回場地上的控制（退休的控制本身或在履行期間安裝的新控制），
     *   由下一個開局的重設重試。
     *
     * @param control 擷取的控制。
     * @return 已退休時為 true；已被取代時為 false。
     */
    internal fun retire(control: OpeningControl): Boolean {
        val obligations = synchronized(lock) { retireLocked(control) } ?: return false
        settleRetired(control, obligations)
        return true
    }

    /**
     * [matchId] 這一場被移除時，結束它在場地上的開局並清理它留下的東西。只在伺服器執行緒呼叫。
     *
     * - 場地上的控制屬於這一場：退休它，見 [retire]。
     * - 場地上的控制屬於之後的場次：這一場的資源與義務可能已隨取代轉移給它。只取出並履行屬於這一場的，
     *   見 [RetirementObligation.matchId]；新場次自己的資源、義務與掛起項目不受影響。沒有完成的放回場地上的控制。
     * - 選擇與取出在同一次鎖內完成，期間不會有新的開局取代場地上的控制。
     *
     * @param venueId 場地。
     * @param matchId 中止的場次。
     */
    internal fun retireMatch(venueId: Uuid, matchId: Uuid) {
        val (control, obligations, retiring) = synchronized(lock) {
            val control = byVenue[venueId] ?: return
            if (control.matchId == matchId) {
                Triple(control, checkNotNull(retireLocked(control)), true)
            } else {
                Triple(control, control.ownResources.removeOfMatch(matchId).asReversed() + control.inherited.removeOfMatch(matchId), false)
            }
        }
        if (retiring) settleRetired(control, obligations) else fulfilOrReturn(control, obligations)
    }

    /**
     * 場地目前的開局在 [matchId] 這一場時，它的牌牆狀態。供開發工具唯讀觀察，不影響任何項目。
     *
     * @param venueId 場地。
     * @param matchId 查詢的場次。
     * @return 牌牆狀態。場地沒有目前的開局（沒有控制或控制已退休）或目前的開局屬於別場時為 null。
     */
    fun wallState(venueId: Uuid, matchId: Uuid): OpeningWallState? {
        val control = synchronized(lock) { byVenue[venueId]?.takeIf { it.matchId == matchId && !it.invalidated } } ?: return null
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
     * 履行 [obligation]，記錄失敗的步驟。
     *
     * @param control 持有義務的開局控制，只用於診斷。
     * @param obligation 要履行的義務。
     * @return 全部步驟都已完成時為 true。
     */
    private fun fulfilLogged(control: OpeningControl, obligation: RetirementObligation): Boolean = obligation.fulfil { step, failure ->
        logger.warn("Opening cleanup step failed: gameId={} obligation={} step={}", control.venueId, obligation.name, step, failure)
    }

    /**
     * 在鎖內退休 [control]：標成已退休、關閉桌中央預約槽，取出自己的資源（依發布的相反順序）與繼承的義務。
     *
     * @param control 要退休的控制。
     * @return 取出的資源與義務。控制已不在場地上或已被取代時為 null。
     */
    private fun retireLocked(control: OpeningControl): List<RetirementObligation>? {
        if (byVenue[control.venueId] !== control || control.superseded) return null
        control.invalidated = true
        control.reservation = ReservationSlot.Closed
        val obligations = control.ownResources.asReversed() + control.inherited
        control.ownResources.clear()
        control.inherited.clear()
        return obligations
    }

    /**
     * 在鎖外補上已退休控制的掛起項目在等的結果，再履行從它取出的資源與義務。
     *
     * @param control 已退休的控制。
     * @param obligations 從它取出的資源與義務。
     */
    private fun settleRetired(control: OpeningControl, obligations: List<RetirementObligation>) {
        control.seat.complete(SeatOutcome.Cancelled)
        control.wall.complete(WallOutcome.Failed(time = null))
        control.dice.compareAndSet(null, DiceOutcome.Failed)
        fulfilOrReturn(control, obligations)
    }

    /**
     * 依序履行取出的資源與義務，沒有完成的放回場地上當下的控制（可能是履行期間安裝的新控制）。
     *
     * @param control 取出時持有它們的控制，只用於診斷。
     * @param obligations 取出的資源與義務。
     */
    private fun fulfilOrReturn(control: OpeningControl, obligations: List<RetirementObligation>) {
        val unfinished = obligations.filterNot { obligation -> fulfilLogged(control, obligation) }
        if (unfinished.isNotEmpty()) synchronized(lock) { byVenue[control.venueId]?.inherited?.addAll(unfinished) }
    }

    /**
     * 在鎖內取出清單中屬於 [matchId] 的資源或義務，保持原本的順序。
     *
     * @param matchId 場次。
     * @return 取出的資源或義務。
     */
    private fun MutableList<RetirementObligation>.removeOfMatch(matchId: Uuid): List<RetirementObligation> = filter { it.matchId == matchId }.also { removed -> removeAll(removed.toSet()) }

    /**
     * 在鎖內判斷 [control] 是否仍是場地目前的開局。
     *
     * @param control 查詢的控制。
     * @return 仍是目前的開局時為 true。
     */
    private fun isCurrentLocked(control: OpeningControl): Boolean = byVenue[control.venueId] === control && !control.superseded && !control.invalidated
}
