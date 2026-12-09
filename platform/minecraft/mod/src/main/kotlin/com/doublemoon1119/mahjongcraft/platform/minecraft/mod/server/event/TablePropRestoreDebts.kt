package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/**
 * 欠一次桌面物件重擺的桌子，每一筆記著欠債的場次：桌中央預約生效、移除那一場桌中央物件之前記下，那一場重擺完成才還清。
 *
 * - 重擺結果依 [TablePropRestoreOutcome] 更新同一場的債務：還清、保留等之後的重擺，或失敗。別場的重擺不影響它。
 * - 失敗累計到 [MAX_FAILED_RESTORES] 次就放棄並記錄 error，不再重試。
 * - 桌中央仍被這一場預約時的失敗不計入次數也不重試，由最後一份預約釋放時的完整重擺處理。
 * - 場次已不是場地目前的場次時由呼叫端以 [retireStale] 直接退休，不重擺。
 * - 正常停機與世界處置時清空；致命錯誤退休時保留，供之後的修復重試。
 * - 一個伺服器 session 一份。
 */
class TablePropRestoreDebts {
    /** 記錄放棄的重擺。 */
    private val logger = mahjongCraftLogger(TablePropRestoreDebts::class)

    /** 欠重擺的桌子與場次，以及各自已失敗的次數。 */
    private val owed = LinkedHashMap<TablePropRestoreDebt, Int>()

    /**
     * 記下桌子欠 [matchId] 這一場一次重擺。已欠的不重設失敗次數。
     *
     * @param tableId 桌子。
     * @param matchId 欠債的場次。
     */
    @Synchronized
    fun owe(tableId: Uuid, matchId: Uuid) {
        owed.putIfAbsent(TablePropRestoreDebt(tableId, matchId), 0)
    }

    /**
     * 欠重擺的桌子與場次。
     *
     * @return 債務清單的複本，依記下的順序。
     */
    @Synchronized
    fun owedDebts(): List<TablePropRestoreDebt> = owed.keys.toList()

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
        val failures = owed[debt] ?: return false
        val charged = if (outcome == TablePropRestoreOutcome.Failed && centerReserved) TablePropRestoreOutcome.Pending else outcome
        return when (charged) {
            TablePropRestoreOutcome.Settled, TablePropRestoreOutcome.Stale -> {
                owed.remove(debt)
                false
            }
            TablePropRestoreOutcome.Pending, TablePropRestoreOutcome.WaitingForArea -> false
            TablePropRestoreOutcome.Failed -> if (failures + 1 >= MAX_FAILED_RESTORES) {
                owed.remove(debt)
                logger.error("Gave up restoring the table props of table {} match {} after {} failed attempts", tableId, matchId, failures + 1)
                false
            } else {
                owed[debt] = failures + 1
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
