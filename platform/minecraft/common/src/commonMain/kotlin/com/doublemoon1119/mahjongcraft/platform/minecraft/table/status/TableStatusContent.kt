package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine

/**
 * 桌面局況面板要顯示的規則公開資料，不含桌子位置與方向。
 *
 * @property seats 依座位順序排列的各家資料。
 * @property dealerSeat 莊家的座位。
 * @property activeSeat 目前輪到的座位。等待其他家反應、結算中或已結束時為 null。
 * @property lines 面板中央的文字行，見 [TableStatusPages]。
 */
data class TableStatusContent(
    val seats: List<TableStatusSeat>,
    val dealerSeat: Int,
    val activeSeat: Int?,
    val lines: List<RoundInfoLine>,
) {
    /** 從權威桌況建立面板資料。 */
    companion object {
        /**
         * 依權威桌況建立面板資料。
         *
         * @param tableState 權威桌況。
         * @param lines 規則提供的面板文字行。
         * @return 面板資料。
         */
        fun of(tableState: TableState, lines: List<RoundInfoLine>): TableStatusContent = TableStatusContent(
            seats = tableState.players.map { player ->
                TableStatusSeat(
                    seatWind = player.seatWind,
                    score = player.score,
                    isFinished = player.id in tableState.finishedPlayerIds,
                )
            },
            dealerSeat = tableState.dealerIndex,
            activeSeat = activeSeatOf(tableState),
            lines = lines,
        )

        /**
         * 目前輪到的座位。
         *
         * @param tableState 權威桌況。
         * @return 輪到的座位。沒有輪到特定一家時為 null。
         */
        fun activeSeatOf(tableState: TableState): Int? = when (tableState.turnPhase) {
            TurnPhase.AwaitingDraw, TurnPhase.AwaitingAction, TurnPhase.AwaitingDiscard -> tableState.currentPlayerIndex
            is TurnPhase.AwaitingDiscardReaction, is TurnPhase.AwaitingRobbingReaction, is TurnPhase.RoundOver -> null
        }
    }
}
