package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport

/**
 * 四川麻將 108 張的四面牌牆。
 *
 * - 莊家面前與對面各 14 墩，左右兩面各 13 墩，換莊時跟著莊家轉。
 * - 沒有保留區：槓後從牌牆尾端補牌，所有牌都可以摸。
 *
 * 墩數分法參考遵義麻將等同樣使用 108 張的玩法：東西兩家各碼 14 墩，南北兩家各碼 13 墩。
 */
object SichuanWallLayout : TileWallLayout {
    /** 依序取得莊家面前、左側、對側與右側的四面牌牆位置。 */
    override fun sideArrangement(dealerSeatIndex: Int): TileWallSideArrangement = TileWallSideArrangement(
        reference = TileWallSideReference.DEALER,
        quarterTurns = listOf(0, 3, 2, 1),
    )

    override fun sideStackCounts(): List<Int> = SIDE_STACK_COUNTS

    override fun resolve(shuffledTiles: List<IdentifiedTile>, opening: WallOpening): TileWallLayoutResult = WallRingLayoutSupport.resolve(
        shuffledTiles = shuffledTiles,
        opening = opening,
        sideStackCounts = SIDE_STACK_COUNTS,
        reservedWallStacks = 0,
    )

    /** 莊家面前、左側、對側與右側的墩數。 */
    private val SIDE_STACK_COUNTS: List<Int> = listOf(14, 13, 14, 13)
}
