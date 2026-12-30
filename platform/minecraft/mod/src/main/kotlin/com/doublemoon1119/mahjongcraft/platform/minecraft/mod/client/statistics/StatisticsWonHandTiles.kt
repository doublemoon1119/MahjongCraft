package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsWonHandDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryRoundStatePresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryTileGroupLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryTileGroupLayoutCalculator

/**
 * 一次和牌排成一列的牌：立牌、各組副露，最後是和牌張。各部分之間保留間距。
 *
 * @property faces 全部牌面，以 [layout] 中的牌索引取得。
 * @property layout 排成一列的位置。超出寬度時整列等比例縮小。
 */
internal class StatisticsWonHandTiles private constructor(val faces: List<TileFaceViewDto>, val layout: HistoryTileGroupLayout) {
    companion object {
        /**
         * 排列一次和牌的牌。
         *
         * @param hand 和牌的牌面。
         * @param maxWidth 一列的最大寬度。
         * @param maxHeight 一列的最大高度。
         * @return 排好的牌。沒有記錄任何牌面時為 null。
         */
        fun of(hand: StatisticsWonHandDto, maxWidth: Int, maxHeight: Int): StatisticsWonHandTiles? {
            val faces = mutableListOf<TileFaceViewDto>()

            /** 把一組牌接在後面。 */
            fun group(tiles: List<TileFaceViewDto>, faceDownIndexes: Set<Int> = emptySet()): HistoryTileGroupLayout {
                val first = faces.size
                faces += tiles
                val group = HistoryTileGroupLayoutCalculator.hand(tiles = tiles.indices.map { first + it }, maxWidth = Float.MAX_VALUE)
                return group.copy(placements = group.placements.map { it.copy(faceDown = it.tile - first in faceDownIndexes) })
            }

            val groups = buildList {
                add(group(hand.standingTiles))
                hand.melds.forEach { add(group(it.tiles, it.faceDownIndexes)) }
                add(group(listOfNotNull(hand.winningTile)))
            }
            if (faces.isEmpty()) return null
            val row = HistoryRoundStatePresenter.combine(groups = groups, maxWidth = Float.MAX_VALUE)
            return StatisticsWonHandTiles(faces = faces, layout = row.scaled(minOf(1f, maxWidth / row.width, maxHeight / row.height)))
        }

        /** 以左上角為準等比例縮放。 */
        private fun HistoryTileGroupLayout.scaled(scale: Float): HistoryTileGroupLayout = HistoryTileGroupLayout(
            placements = placements.map { it.copy(x = it.x * scale, y = it.y * scale, width = it.width * scale, height = it.height * scale) },
            width = width * scale,
            height = height * scale,
        )
    }
}
