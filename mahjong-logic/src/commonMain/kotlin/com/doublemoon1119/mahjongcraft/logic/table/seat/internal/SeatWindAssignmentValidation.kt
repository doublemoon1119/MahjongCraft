package com.doublemoon1119.mahjongcraft.logic.table.seat.internal

import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.seat.SeatWindAssignmentContext
import com.doublemoon1119.mahjongcraft.logic.table.seat.SeatWindAssignmentPolicy
import kotlin.uuid.Uuid

/**
 * 執行 policy 並驗證規則回傳的映射可安全套用到桌況。
 *
 * @param context 本局自風指派上下文。
 * @return 通過完整性與唯一性檢查的自風映射。
 */
fun SeatWindAssignmentPolicy.assignValidated(context: SeatWindAssignmentContext): Map<Uuid, Wind> {
    val assignment = assign(context)
    val expectedPlayerIds = context.playerIdsInTurnOrder.toSet()
    require(assignment.keys == expectedPlayerIds) {
        "Seat wind assignment must contain exactly the table players; " +
            "missing=${expectedPlayerIds - assignment.keys}, unknown=${assignment.keys - expectedPlayerIds}"
    }
    require(assignment.values.distinct().size == assignment.size) {
        "Seat wind assignment must not contain duplicate winds"
    }
    return assignment
}
