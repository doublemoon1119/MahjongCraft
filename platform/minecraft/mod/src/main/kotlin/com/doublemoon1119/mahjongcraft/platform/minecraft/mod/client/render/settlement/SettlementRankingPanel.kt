package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementRankingSnapshot
import net.minecraft.network.chat.Component

/**
 * 量測好的排名頁內容與大小。輪流展開不同玩家的明細時，大小保持不變。
 *
 * @property players 排名面板上的玩家。
 * @property statuses 每位玩家的狀態文字。沒有狀態欄時為 null。
 * @property columns 排名各欄的位置。
 * @property linesById 每位玩家的收付明細。
 * @property breakdown 明細區各欄的位置，也決定面板寬度。
 * @property turnOrder 輪流展開明細的玩家與行數。
 * @property areaTop 明細區上緣。
 * @property bottom 面板下界，還沒有往上移。
 */
internal data class SettlementRankingPanel(
    val players: List<SettlementRankingSnapshot>,
    val statuses: Map<String, Component?>?,
    val columns: SettlementRankingLayout,
    val linesById: Map<String, List<SettlementPaymentBreakdown.Line>>,
    val breakdown: SettlementPaymentBreakdown.Columns,
    val turnOrder: List<Pair<String, Int>>,
    val areaTop: Float,
    val bottom: Float,
) {
    /** 面板寬度的一半。 */
    val halfWidth: Float
        get() = breakdown.panelHalfWidth

    /** 明細區頭像的左界。明細區從名次欄的左界開始，不對齊排名列的頭像欄。 */
    val areaFaceLeftX: Float
        get() = areaFaceLeftOf(columns)

    /** 明細區名稱與項目的左界。 */
    val areaNameLeftX: Float
        get() = areaNameLeftOf(columns)

    companion object {
        /**
         * 明細區頭像的左界。
         *
         * @param columns 排名各欄的位置。
         * @return 左界。
         */
        fun areaFaceLeftOf(columns: SettlementRankingLayout): Float = columns[SettlementRankingColumnId.RANK].left

        /**
         * 明細區名稱與項目的左界。頭像與名稱的距離和排名列相同。
         *
         * @param columns 排名各欄的位置。
         * @return 左界。
         */
        fun areaNameLeftOf(columns: SettlementRankingLayout): Float = areaFaceLeftOf(columns) + columns[SettlementRankingColumnId.NAME].left - columns[SettlementRankingColumnId.FACE].left
    }
}
