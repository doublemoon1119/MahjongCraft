package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusSeat

/**
 * 桌面局況面板這一幀要畫的內容。
 *
 * @property seats 依座位順序排列的各家資料。
 * @property dealerSeat 莊家的座位。
 * @property tableFacing 麻將桌的水平朝向。
 * @property page 中央要顯示的頁面。
 * @property remainingCount 剩餘張數，只在文字頁顯示。沒有時為 null。
 * @property viewerYaw 觀看者在桌子的哪一側，中央的文字朝向這一側。以南側為 0 度、東側為 90 度。
 * @property turnOpacity 依座位取得「輪到誰」提示的不透明度，0 到 1。
 */
internal data class TableStatusPanelContent(
    val seats: List<TableStatusSeat>,
    val dealerSeat: Int,
    val tableFacing: MahjongTableFacing,
    val page: TableStatusPages.Page,
    val remainingCount: Int?,
    val viewerYaw: Float,
    val turnOpacity: (Int) -> Float,
)
