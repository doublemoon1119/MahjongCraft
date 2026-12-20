package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile

/**
 * 整桌一起算每個座位的牌區：每個座位的手牌與第二列都避開其他座位的副露與移出的牌。
 *
 * 一個座位改排時，鄰座要避開的範圍跟著改變，所以反覆計算到各座位要避開的範圍不再改變為止。
 */
object MahjongTableAreaLayout {
    /**
     * 算出每個座位要避開的其他座位的牌。
     *
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param wallClearance 牌牆在這一局剩下時間裡可能佔到的範圍。沒有實體牌牆時為 null。
     * @param seats 依座位順序排列的牌區內容。
     * @return 依座位順序排列、每個座位要避開的範圍，傳給 [MahjongPlayerAreaLayout]。
     */
    fun obstaclesBySeat(
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        wallClearance: MahjongTableWallClearance?,
        seats: List<MahjongSeatAreaContent>,
    ): List<MahjongSeatAreaObstacles> {
        var obstacles = List(seats.size) { MahjongSeatAreaObstacles.EMPTY }
        repeat(seats.size * 2 + 2) {
            val tableTiles = seats.mapIndexed { seatIndex, content ->
                val side = seatLayout.sideOf(seatIndex)
                MahjongPlayerAreaLayout.areaTiles(
                    tileLayout = tileLayout,
                    wallClearance = wallClearance?.forSeat(seatLayout, seatIndex),
                    otherSeatTiles = obstacles[seatIndex],
                    melds = content.melds,
                    setAsideTileCount = content.setAsideTileCount,
                    standingTileCount = content.standingTileCount,
                    playerCount = seats.size,
                ).map { tile -> MahjongTileTableLayout.tableFootprint(tile.x, tile.z, tile.isSideways, side) }
            }
            val next = seats.indices.map { seatIndex ->
                val others = tableTiles.filterIndexed { index, _ -> index != seatIndex }.flatten()
                if (others.isEmpty()) {
                    MahjongSeatAreaObstacles.EMPTY
                } else {
                    val local = MahjongTileTableLayout.seatWallClearance(MahjongTableWallClearance(longestSideStacks = 0, tileSize = tileLayout.tileSize, footprints = others), seatLayout.sideOf(seatIndex))
                    MahjongSeatAreaObstacles(local.footprints)
                }
            }
            if (next == obstacles) return next
            obstacles = next
        }
        return obstacles
    }
}
