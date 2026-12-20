package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

/**
 * 從一個座位看出去，其他座位的副露與移出的牌佔到的範圍。由 [MahjongTableAreaLayout.obstaclesBySeat] 建立。
 *
 * 手牌往桌角平移時不碰到這些牌，排到第二列的牌也避開這些牌。
 *
 * @property footprints 其他座位每張牌佔用的範圍，以這個座位的方向表示。
 */
class MahjongSeatAreaObstacles internal constructor(
    internal val footprints: List<SeatWallFootprint>,
) {
    override fun equals(other: Any?): Boolean = other is MahjongSeatAreaObstacles && footprints == other.footprints

    override fun hashCode(): Int = footprints.hashCode()

    companion object {
        /** 沒有其他座位的牌。 */
        val EMPTY: MahjongSeatAreaObstacles = MahjongSeatAreaObstacles(emptyList())
    }
}
