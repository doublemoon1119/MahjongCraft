package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/**
 * 欠一次桌面物件重擺的桌子，每一筆記著欠債的場次：桌中央預約生效、移除那一場桌中央物件之前記下，那一場重擺完成才還清。
 *
 * - 重擺結果依 [TablePropRestoreOutcome] 更新同一場的債務：還清、保留等之後的重擺，或失敗。別場的重擺不影響它。
 * - 失敗累計到 [MAX_FAILED_RESTORES] 次就放棄並記錄 error，不再重試。
 * - 桌中央仍被這一場預約時的失敗不計入次數也不重試，由最後一份預約釋放時的完整重擺處理。
 * - 最後一份生效中的預約釋放時標成待重擺（[markRepaintDue]）。待重擺的債務每個 tick 都交出一次重擺請求（[dueRepaints]），
 *   直到還清、退休或桌中央又被預約，所以釋放之後的重擺被取消、世界暫時不可用或請求被丟棄時，之後的 tick 仍會補畫。
 * - 場次已不是場地目前的場次時由呼叫端以 [retireStale] 直接退休，不重擺。
 * - 正常停機與世界處置時清空；致命錯誤退休時保留，供之後的修復重試。
 * - 一個伺服器 session 一份。
 */
class TablePropRestoreDebts {
    /** 記錄放棄的重擺。 */
    private val logger = mahjongCraftLogger(TablePropRestoreDebts::class)

    /** 欠重擺的桌子與場次，以及各自的狀態。 */
    private val owed = LinkedHashMap<TablePropRestoreDebt, DebtState>()

    /**
     * 記下桌子欠 [matchId] 這一場一次重擺，在桌中央預約生效之前呼叫。已欠的不重設失敗次數，但不再待重擺：桌中央又被預約，
     * 等它釋放。
     *
     * @param tableId 桌子。
     * @param matchId 欠債的場次。
     */
    @Synchronized
    fun owe(tableId: Uuid, matchId: Uuid) {
        owed.getOrPut(TablePropRestoreDebt(tableId, matchId)) { DebtState() }.repaintDue = false
    }

    /**
     * [matchId] 這一場最後一份生效中的桌中央預約已釋放：標成待重擺。沒有欠這一場重擺時不做事。
     *
     * @param tableId 桌子。
     * @param matchId 釋放預約的場次。
     */
    @Synchronized
    fun markRepaintDue(tableId: Uuid, matchId: Uuid) {
        owed[TablePropRestoreDebt(tableId, matchId)]?.repaintDue = true
    }

    /**
     * 待重擺的債務，見 [markRepaintDue]。
     *
     * @return 債務清單的複本，依記下的順序。
     */
    @Synchronized
    fun dueRepaints(): List<TablePropRestoreDebt> = owed.filterValues { it.repaintDue }.keys.toList()

    /**
     * 欠重擺的桌子與場次。
     *
     * @return 債務清單的複本，依記下的順序。
     */
    @Synchronized
    fun owedDebts(): List<TablePropRestoreDebt> = owed.keys.toList()

    /**
     * 桌子是否欠任何一場重擺。
     *
     * @param tableId 桌子。
     * @return 欠重擺時為 true。
     */
    @Synchronized
    fun owes(tableId: Uuid): Boolean = owed.keys.any { it.tableId == tableId }

    /** 是否還有欠重擺的桌子。 */
    @Synchronized
    fun hasDebt(): Boolean = owed.isNotEmpty()

    /**
     * 依 [matchId] 這一場一次重擺的結果更新同一場的債務。沒有欠這一場重擺時不做事。
     *
     * @param tableId 桌子。
     * @param matchId 重擺的場次。
     * @param outcome 重擺結果。
     * @param centerReserved 桌中央是否仍有這一場生效中的預約；為 true 時失敗當成保留。
     * @return 重擺失敗、仍要再試時為 true。
     */
    @Synchronized
    internal fun record(tableId: Uuid, matchId: Uuid, outcome: TablePropRestoreOutcome, centerReserved: Boolean = false): Boolean {
        val debt = TablePropRestoreDebt(tableId, matchId)
        val state = owed[debt] ?: return false
        val charged = if (outcome == TablePropRestoreOutcome.Failed && centerReserved) TablePropRestoreOutcome.Pending else outcome
        return when (charged) {
            TablePropRestoreOutcome.Settled, TablePropRestoreOutcome.Stale -> {
                owed.remove(debt)
                false
            }
            // 桌中央仍被預約：等那份預約釋放時再標成待重擺。
            TablePropRestoreOutcome.Pending -> {
                state.repaintDue = false
                false
            }
            TablePropRestoreOutcome.WaitingForArea -> false
            TablePropRestoreOutcome.Failed -> if (state.failures + 1 >= MAX_FAILED_RESTORES) {
                owed.remove(debt)
                logger.error("Gave up restoring the table props of table {} match {} after {} failed attempts", tableId, matchId, state.failures + 1)
                false
            } else {
                state.failures++
                true
            }
        }
    }

    /**
     * 退休桌子不屬於 [currentMatchId] 的債務，不重擺。
     *
     * @param tableId 桌子。
     * @param currentMatchId 場地目前的場次。沒有對局時為 null，這張桌子的債務全部退休。
     */
    @Synchronized
    fun retireStale(tableId: Uuid, currentMatchId: Uuid?) {
        owed.keys.removeIf { it.tableId == tableId && it.matchId != currentMatchId }
    }

    /**
     * 還清桌子的全部債務，例如桌子位置已刪除。
     *
     * @param tableId 桌子。
     */
    @Synchronized
    fun settleTable(tableId: Uuid) {
        owed.keys.removeIf { it.tableId == tableId }
    }

    /** 清空，正常停機與世界處置時呼叫。 */
    @Synchronized
    fun clear() {
        owed.clear()
    }

    /**
     * 一筆債務的狀態。
     *
     * @property failures 已失敗的次數。
     * @property repaintDue 最後一份預約已釋放、還沒有還清。
     */
    private class DebtState(var failures: Int = 0, var repaintDue: Boolean = false)

    /** 常數。 */
    private companion object {
        /** 放棄之前允許的失敗次數。 */
        const val MAX_FAILED_RESTORES = 5
    }
}

/** 一次桌面物件重擺對債務的意義。 */
internal enum class TablePropRestoreOutcome {
    /** 已完整擺好且桌子沒有生效中的桌中央預約，或桌子已不存在：還清。 */
    Settled,

    /** 桌中央仍被預約：保留，等預約釋放時的重擺。 */
    Pending,

    /** 桌子所在世界或搜尋範圍的區塊與保存實體尚未載入：保留，不計入失敗次數，等範圍載入後的重擺。 */
    WaitingForArea,

    /** 生成失敗：保留並重試，直到失敗次數上限。 */
    Failed,

    /** 擺放時這一場已不是場地目前的場次：沒有擺放，這一場的債務退休。 */
    Stale,
}
