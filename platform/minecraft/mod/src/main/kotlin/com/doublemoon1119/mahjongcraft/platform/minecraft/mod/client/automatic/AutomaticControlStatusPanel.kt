package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

/**
 * 正式自動操作狀態 HUD 目前顯示的內容與位置。
 *
 * @property rows 依顯示順序排列的狀態列。
 * @property layout 這些狀態列在畫面上的佈局。
 */
internal data class AutomaticControlStatusPanel(
    val rows: List<AutomaticControlStatusRow>,
    val layout: AutomaticControlStatusHudLayout,
)
