package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import kotlin.uuid.Uuid

/**
 * 追蹤同桌同一批開局 presentation 的世代與失敗狀態。
 *
 * - Flow 的 publisher 契約不攜帶平台 operation token。
 * - 新開局的第一段註冊建立新世代，新世代會使舊世代失效：
 *   - 有開門動畫的牌牆註冊以 [begin] 建立。
 *   - 沒有實體牌牆的開局，由擲骰或發牌中最先註冊的一段以 [joinOrBegin] 建立。
 * - 同批之後的註冊以 [getRegisteringTicket] 或 [joinOrBegin] 取得同一張 [Ticket]，直到初次發牌完成註冊後由 [finishRegistration]
 *   關閉捕捉窗口。已經捕捉的工作仍可執行。
 * - 每張 [Ticket] 記錄所屬場次，捕捉與失效只作用在同一場。
 * - 本類別只負責同批開局的 fail-stop，不取代 [TablePresentationBusyTracker]。
 * - 第一次不可恢復例外由 [fail] 標記，讓同批尚未執行的工作停止碰觸可能已損壞的世界 entity index。
 */
class TableOpeningPresentationOperationTracker {
    /** 各桌最新開局世代及其第一筆失敗狀態。 */
    private val latestByTable = mutableMapOf<Uuid, State>()

    /** 仍可捕捉後續同步發布工作的開局批次。 */
    private val openRegistrationByTable = mutableMapOf<Uuid, Ticket>()

    /** 程序生命週期內持續遞增，清理 session 後也不重用舊工作身分。 */
    private var nextGeneration: Long = 1L

    /**
     * 建立新世代並開啟後續 presentation 的捕捉窗口。
     *
     * @param tableId 新開局所屬桌子。
     * @param matchId 新開局所屬場次。
     * @return 新世代的批次識別。
     */
    @Synchronized
    fun begin(tableId: Uuid, matchId: Uuid): Ticket {
        check(nextGeneration < Long.MAX_VALUE) { "Opening presentation generation exhausted" }
        val generation = nextGeneration++
        val ticket = Ticket(tableId, matchId, generation)
        latestByTable[tableId] = State(ticket)
        openRegistrationByTable[tableId] = ticket
        return ticket
    }

    /**
     * 取得目前仍在同步註冊中的開局批次。一般回合 presentation 回傳 `null`。
     *
     * @param tableId 要查詢的桌子。
     * @param matchId 查詢者所屬場次。
     * @return 屬於 [matchId] 且仍在捕捉窗口中的批次。一般回合或屬於別場時為 null。
     */
    @Synchronized
    fun getRegisteringTicket(tableId: Uuid, matchId: Uuid): Ticket? = openRegistrationByTable[tableId]?.takeIf { it.matchId == matchId }

    /**
     * 取得同場仍在捕捉窗口中的批次，沒有時建立新世代。供沒有牌牆註冊開啟批次的開局使用。
     *
     * @param tableId 開局所屬桌子。
     * @param matchId 開局所屬場次。
     * @return 同批開局共用的批次識別。
     */
    @Synchronized
    fun joinOrBegin(tableId: Uuid, matchId: Uuid): Ticket = getRegisteringTicket(tableId, matchId) ?: begin(tableId, matchId)

    /**
     * 取得桌子最新的開局批次，不論是否已失敗或關閉捕捉窗口。
     *
     * @param tableId 要查詢的桌子。
     * @return 最新批次。這張桌子沒有開局過時為 null。
     */
    @Synchronized
    fun latestTicket(tableId: Uuid): Ticket? = latestByTable[tableId]?.ticket

    /**
     * 關閉捕捉窗口。已排入 coroutine 的 [ticket] 仍保持有效。
     *
     * @param ticket 要完成同步註冊的開局批次。
     */
    @Synchronized
    fun finishRegistration(ticket: Ticket) {
        if (openRegistrationByTable[ticket.tableId] == ticket) {
            openRegistrationByTable.remove(ticket.tableId)
        }
    }

    /**
     * 判斷工作是否仍屬最新且尚未失敗的世代。沒有開局 ticket 的一般 presentation 一律可執行。
     *
     * @param ticket 工作捕捉到的批次。一般 presentation 傳 null。
     * @return 沒有批次，或仍屬最新且未失敗批次時為 true。
     */
    @Synchronized
    fun mayRun(ticket: Ticket?): Boolean {
        if (ticket == null) return true
        val state = latestByTable[ticket.tableId] ?: return false
        return state.ticket == ticket && !state.failed
    }

    /**
     * 將最新世代標記為失敗。舊世代或已失敗世代不重複改寫第一筆失敗資料。
     *
     * @param ticket 失敗工作捕捉到的批次。一般 presentation 可為 null。
     * @param stage 失敗的呈現階段名稱。
     * @param cause 原始失敗原因。
     * @param clearCurrentState 僅在目前世代第一次失敗時清除該世代的暫存資料。必須是立即完成的記憶體操作。
     * @return 包含批次與階段資訊的例外。
     */
    @Synchronized
    fun fail(
        ticket: Ticket?,
        stage: String,
        cause: Throwable,
        clearCurrentState: () -> Unit = {},
    ): OpeningPresentationOperationException {
        if (ticket != null) {
            val state = latestByTable[ticket.tableId]
            if (state?.ticket == ticket && !state.failed) {
                state.failed = true
                state.failedStage = stage
                clearCurrentState()
            }
        }
        return OpeningPresentationOperationException(ticket, stage, cause)
    }

    /** 清除 server session 的所有記憶體狀態。 */
    @Synchronized
    fun clearAll() {
        latestByTable.clear()
        openRegistrationByTable.clear()
    }

    /**
     * 使指定桌子屬於 [matchId] 的開局呈現失效，保留世代計數，避免重新開局後舊工作再次有效。別場的批次不受影響。
     *
     * @param tableId 桌子。
     * @param matchId 要失效的場次。null 表示不論場次。
     */
    @Synchronized
    fun invalidate(tableId: Uuid, matchId: Uuid?) {
        val state = latestByTable[tableId] ?: return
        if (matchId != null && state.ticket.matchId != matchId) return
        state.failed = true
        if (openRegistrationByTable[tableId] == state.ticket) openRegistrationByTable.remove(tableId)
    }

    /**
     * 一次開局 presentation 批次的穩定身分。
     *
     * @property tableId 批次所屬桌子。
     * @property matchId 批次所屬場次。
     * @property generation 此桌遞增的開局世代。
     */
    data class Ticket(
        val tableId: Uuid,
        val matchId: Uuid,
        val generation: Long,
    )

    /**
     * 最新世代的可變失敗狀態。
     *
     * @property ticket 此狀態所屬的世代。
     * @property failed 是否已有不可恢復失敗。
     * @property failedStage 第一個失敗的呈現階段。尚未失敗時為 null。
     */
    private data class State(
        val ticket: Ticket,
        var failed: Boolean = false,
        var failedStage: String? = null,
    )
}
