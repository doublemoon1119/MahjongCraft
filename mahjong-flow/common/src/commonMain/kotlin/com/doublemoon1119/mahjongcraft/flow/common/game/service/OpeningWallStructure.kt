package com.doublemoon1119.mahjongcraft.flow.common.game.service

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import kotlin.uuid.Uuid

/**
 * 一局實體牌牆的兩種位置：剛完成組裝時的格位，與規則決定的開門後最終布局。
 *
 * - 兩者描述同一組牌，牌張集合必須一致。
 * - 兩者都不可為空；沒有實體牌牆時以 `null` 表示，不用空的結構。
 *
 * @property assemblyStructure 牌牆完成組裝、尚未開門時的面／墩／層格位。
 * @property layout 所有牌（含一般摸牌區與規則保留區）的完整抽象位置。
 */
data class OpeningWallStructure(
    val assemblyStructure: Map<Uuid, TileWallPosition>,
    val layout: TileWallPhysicalLayout,
) {
    init {
        require(layout.placements.isNotEmpty()) { "An opening wall structure needs at least one tile" }
        require(assemblyStructure.keys == layout.placements.keys) { "Wall assembly and final layout must contain the same tiles" }
    }
}
