package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import kotlin.uuid.Uuid

/**
 * 自動測試以 [DebugGameScenarioLoader.loadHeld] 載入情境後，讓牌桌保持忙碌、對局停在載入的局面，直到測試結束觀察。只用一次。
 *
 * 狀態：
 *
 * - 開放：還沒換上情境。這時結束時直接結束，之後的換上不寫入任何東西。
 * - 已預留：載入在寫入對局的那一次更新中預留了換上，接著寫入並提交呈現；兩者都可能失敗，失敗時由載入呼叫 [fail]。
 *   這時結束只記下要求，交接結束或失敗時才放開。
 * - 持有：已取得忙碌標記。交接結束時有結束的要求就放開，否則一直持有到結束。
 * - 已放開：忙碌標記已完成，不再改變。
 *
 * 從開放以外的狀態離開時，最後一定是已放開，或是持有而且沒有結束的要求。狀態的改變都在同一把鎖內完成、不暫停，可以在任何執行緒呼叫。
 *
 * @property afterReserve 預留成功之後、仍在更新內時執行，在鎖外。只供測試在這個時間點結束。丟出例外時持有直接放開，例外照常往外傳。
 * @property afterHandoff [finishHandoff] 或改變了狀態的 [fail] 之後執行，在鎖外。只供測試觀察交接剛結束時的忙碌標記。
 */
internal class DebugScenarioFixtureHold(
    private val afterReserve: () -> Unit = {},
    private val afterHandoff: () -> Unit = {},
) {
    /** 目前的狀態。 */
    private var state: State = State.OPEN

    /** 已取得的忙碌標記。持有時才有。 */
    private var lease: TablePresentationBusyTracker.PendingLease? = null

    /** 預留之後是否已要求結束。 */
    private var closeRequested = false

    /** 交接是否已結束。 */
    private var handedOff = false

    /** 持有中的忙碌標記。沒有持有時為 null。查詢牌桌除了這個標記之外是否還忙碌時使用。 */
    val heldLease: TablePresentationBusyTracker.PendingLease?
        @Synchronized get() = lease

    /** 預留時要換上的場次。還沒預留時為 null。載入失敗時，呼叫端以它知道牌桌上可能是哪一場。 */
    var reservedMatchId: Uuid? = null
        @Synchronized get
        private set

    /** 是否已經結束或要求結束。載入等牌桌可以換上時每一輪讀一次，結束了就不再等。 */
    val isClosed: Boolean
        @Synchronized get() = state == State.RELEASED || closeRequested

    /**
     * 在寫入對局的更新內預留換上。必須在情境已建立並驗證之後、任何副作用（排除場次、寫入）之前呼叫。
     *
     * @param matchId 要換上的場次，預留成功時記為 [reservedMatchId]。
     * @return 預留成功時為 true。已結束時為 false，這時更新不寫入任何東西。
     * @throws IllegalStateException 已經預留過時拋出。
     * @throws Throwable [afterReserve] 丟出的例外，這時持有已放開，更新不應寫入任何東西。
     */
    fun tryReserve(matchId: Uuid): Boolean {
        val reserved = synchronized(this) {
            when (state) {
                State.OPEN -> {
                    state = State.RESERVED
                    reservedMatchId = matchId
                    true
                }
                State.RELEASED -> false
                State.RESERVED, State.HELD -> error("The fixture hold was already reserved")
            }
        }
        if (reserved) {
            try {
                afterReserve()
            } catch (error: Throwable) {
                fail()
                throw error
            }
        }
        return reserved
    }

    /**
     * 記下換上後取得的忙碌標記。在同一次場地寫入內、提交呈現之前呼叫。
     *
     * @param lease 忙碌標記。
     * @throws IllegalStateException 沒有預留時拋出。
     */
    @Synchronized
    fun adopt(lease: TablePresentationBusyTracker.PendingLease) {
        check(state == State.RESERVED) { "The fixture hold adopts a lease only after its reservation" }
        this.lease = lease
        state = State.HELD
    }

    /** 交接正常結束：呈現已提交。有結束的要求時放開忙碌標記。 */
    fun finishHandoff() {
        synchronized(this) {
            check(state == State.HELD) { "The fixture hold finishes its handoff only while it holds the lease" }
            handedOff = true
            if (closeRequested) release()
        }
        afterHandoff()
    }

    /** 預留之後的換上或交接失敗：放開已取得的忙碌標記。不在預留之後時沒有作用。 */
    fun fail() {
        val released = synchronized(this) {
            (state == State.RESERVED || state == State.HELD).also { if (it) release() }
        }
        if (released) afterHandoff()
    }

    /**
     * [close] 並在同一個同步區塊中讀 [reservedMatchId]。回傳 null 時之後的 [tryReserve] 一定失敗，不會再換上任何場次；
     * 回傳場次時，那一場可能仍在換上的途中。
     *
     * @return 結束當下已預留的場次。沒有預留時為 null。
     */
    @Synchronized
    fun closeAndReservedMatchId(): Uuid? {
        close()
        return reservedMatchId
    }

    /** 結束。重複呼叫沒有作用，見類別說明。 */
    @Synchronized
    fun close() {
        when (state) {
            State.OPEN -> state = State.RELEASED
            State.RESERVED -> closeRequested = true
            State.HELD -> if (handedOff) release() else closeRequested = true
            State.RELEASED -> Unit
        }
    }

    /** 完成忙碌標記並進入已放開。在鎖內呼叫。 */
    private fun release() {
        lease?.complete()
        lease = null
        state = State.RELEASED
    }

    /** 持有的狀態。 */
    private enum class State {
        /** 還沒換上情境。 */
        OPEN,

        /** 已預留換上，還沒取得忙碌標記。 */
        RESERVED,

        /** 已取得忙碌標記。 */
        HELD,

        /** 忙碌標記已完成或從未取得，不再改變。 */
        RELEASED,
    }
}
