package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlin.uuid.Uuid

/**
 * 欠一次桌面物件重擺的桌子：桌中央預約生效、移除桌中央物件之前記下，重擺完成才還清。
 *
 * - 重擺結果依 [TablePropRestoreOutcome] 更新：還清、保留等之後的重擺，或失敗。
 * - 失敗累計到 [MAX_FAILED_RESTORES] 次就放棄並記錄 error，不再重試。
 * - 桌中央仍被預約時的失敗不計入次數也不重試，由最後一份預約釋放時的完整重擺處理。
 * - 正常停機與世界處置時清空；致命錯誤退休時保留，供之後的修復重試。
 * - 一個伺服器 session 一份。
 */
class TablePropRestoreDebts {
    /** 記錄放棄的重擺。 */
    private val logger = mahjongCraftLogger(TablePropRestoreDebts::class)

    /** 欠重擺的桌子與各自已失敗的次數。 */
    private val owed = HashMap<Uuid, Int>()

    /**
     * 記下桌子欠一次重擺。已欠的不重設失敗次數。
     *
     * @param tableId 桌子。
     */
    @Synchronized
    fun owe(tableId: Uuid) {
        owed.putIfAbsent(tableId, 0)
    }

    /**
     * 欠重擺的桌子。
     *
     * @return 桌子清單的複本。
     */
    @Synchronized
    fun owedTables(): List<Uuid> = owed.keys.toList()

    /** 是否還有欠重擺的桌子。 */
    @Synchronized
    fun hasDebt(): Boolean = owed.isNotEmpty()

    /**
     * 依一次重擺的結果更新債務。桌子沒有欠重擺時不做事。
     *
     * @param tableId 桌子。
     * @param outcome 重擺結果。
     * @param centerReserved 桌中央是否仍有生效中的預約；為 true 時失敗當成保留。
     * @return 重擺失敗、仍要再試時為 true。
     */
    @Synchronized
    internal fun record(tableId: Uuid, outcome: TablePropRestoreOutcome, centerReserved: Boolean = false): Boolean {
        val failures = owed[tableId] ?: return false
        val charged = if (outcome == TablePropRestoreOutcome.Failed && centerReserved) TablePropRestoreOutcome.Pending else outcome
        return when (charged) {
            TablePropRestoreOutcome.Settled -> {
                owed.remove(tableId)
                false
            }
            TablePropRestoreOutcome.Pending, TablePropRestoreOutcome.WaitingForArea -> false
            TablePropRestoreOutcome.Failed -> if (failures + 1 >= MAX_FAILED_RESTORES) {
                owed.remove(tableId)
                logger.error("Gave up restoring the table props of table {} after {} failed attempts", tableId, failures + 1)
                false
            } else {
                owed[tableId] = failures + 1
                true
            }
        }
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
}
