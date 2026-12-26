package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 操作按鈕與倒數的位置。
 *
 * @property buttons 由左至右各個按鈕的範圍，不含跳過。
 * @property skip 跳過按鈕的範圍。不能跳過時為 null。
 * @property countdown 倒數的範圍，數字靠左對齊。
 * @property row 第一列按鈕的範圍，沒有按鈕時也不變。
 * @property textBottom 按鈕上方說明文字的下界。沒有按鈕時文字放在按鈕的位置。
 */
internal data class MouseModeActionLayout(
    val buttons: List<ScreenRectangle>,
    val skip: ScreenRectangle?,
    val countdown: ScreenRectangle,
    val row: ScreenRectangle,
    val textBottom: Int,
)
