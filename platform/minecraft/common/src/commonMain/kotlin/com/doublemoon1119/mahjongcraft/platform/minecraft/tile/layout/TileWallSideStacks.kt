package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition

/**
 * 每面牌牆的墩數，依面的順序排列。各面墩數可以不同，例如 108 張牌排成 14、13、14、13 墩。
 *
 * - 牌牆一圈的墩位依面的順序接續編號：先是第一面的墩，接著第二面，以此類推，最後一面之後回到第一面。
 * - 每面牌牆依自己的墩數置中在桌邊；四面牌牆離桌心的距離都依 [longest] 計算，圍成正方形。
 *
 * @property counts 每面牌牆的墩數。
 */
data class TileWallSideStacks(val counts: List<Int>) {
    init {
        require(counts.isNotEmpty()) { "A wall needs at least one side" }
        require(counts.all { it > 0 }) { "Stacks per side must be positive: $counts" }
    }

    /** 牌牆面數。 */
    val sideCount: Int get() = counts.size

    /** 最長一面的墩數。 */
    val longest: Int = counts.max()

    /** 一圈牌牆的總墩數。 */
    val total: Int = counts.sum()

    /** 每一面第一墩在一圈中的編號。 */
    private val sideStarts: List<Int> = counts.runningFold(0, Int::plus).dropLast(1)

    /**
     * 取得 [side] 面 [stack] 墩在一圈中的編號。
     *
     * @param side 面的 index。
     * @param stack 面內墩位 index。
     * @return 一圈中的墩位編號。
     */
    fun circularIndex(side: Int, stack: Int): Int {
        require(side in counts.indices) { "Side $side out of range for $sideCount sides" }
        require(stack in 0 until counts[side]) { "Stack $stack out of range for ${counts[side]} stacks on side $side" }
        return sideStarts[side] + stack
    }

    /**
     * 取得一圈中第 [circularIndex] 墩所在的面與面內墩位。超出一圈時依面數循環。
     *
     * @param circularIndex 一圈中的墩位編號。
     * @param layer 墩內牌張層數。
     * @return 對應的牌牆位置。
     */
    fun positionAt(circularIndex: Int, layer: Int = 0): TileWallPosition {
        val normalized = circularIndex.mod(total)
        val side = sideStarts.indexOfLast { it <= normalized }
        return TileWallPosition(side = side, stack = normalized - sideStarts[side], layer = layer)
    }

    /**
     * 一圈中第 [circularIndex] 墩是否是該面的最後一墩，也就是下一墩轉到下一面。
     *
     * @param circularIndex 一圈中的墩位編號，超出一圈時依面數循環。
     * @return 是該面最後一墩時為 true。
     */
    fun isLastStackOfSide(circularIndex: Int): Boolean {
        val position = positionAt(circularIndex)
        return position.stack == counts[position.side] - 1
    }

    companion object {
        /**
         * 每面墩數相同的牌牆。
         *
         * @param sideCount 牌牆面數。
         * @param stacksPerSide 每面的墩數。
         * @return 每面墩數相同的牌牆。
         */
        fun uniform(sideCount: Int, stacksPerSide: Int): TileWallSideStacks = TileWallSideStacks(List(sideCount) { stacksPerSide })

        /**
         * 從一副完整牌牆的所有位置算出每面的墩數。
         *
         * @param positions 完整牌牆每張牌的位置，每面每墩至少一張。
         * @return 每面的墩數。
         */
        fun of(positions: Collection<TileWallPosition>): TileWallSideStacks {
            val bySide = positions.groupBy { it.side }
            val sideCount = (bySide.keys.maxOrNull() ?: -1) + 1
            return TileWallSideStacks(List(sideCount) { side -> bySide[side].orEmpty().maxOf { it.stack + 1 } })
        }
    }
}
