package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement

/**
 * 一家在畫面上的哪一側，與從鏡頭看過去的方向相同。
 *
 * @property element 這一家的資訊使用哪一個位置設定。
 */
internal enum class MouseModeInfoSide(val element: MouseModeHudElement) {
    /** 自己。 */
    SELF(MouseModeHudElement.PLAYER_SELF),

    /** 下家。 */
    RIGHT(MouseModeHudElement.PLAYER_RIGHT),

    /** 對家。 */
    ACROSS(MouseModeHudElement.PLAYER_ACROSS),

    /** 上家。 */
    LEFT(MouseModeHudElement.PLAYER_LEFT),
    ;

    companion object {
        /** 從上方看，逆時針排列的桌邊。與輪到出牌的順序相同。 */
        private val COUNTERCLOCKWISE = listOf(MahjongTableSide.SOUTH, MahjongTableSide.EAST, MahjongTableSide.NORTH, MahjongTableSide.WEST)

        /**
         * 一家在畫面上的哪一側。
         *
         * @param side 這一家坐的桌邊。
         * @param own 自己坐的桌邊。
         * @return 畫面上的方向。
         */
        fun of(side: MahjongTableSide, own: MahjongTableSide): MouseModeInfoSide = entries[(COUNTERCLOCKWISE.indexOf(side) - COUNTERCLOCKWISE.indexOf(own)).mod(entries.size)]
    }
}
