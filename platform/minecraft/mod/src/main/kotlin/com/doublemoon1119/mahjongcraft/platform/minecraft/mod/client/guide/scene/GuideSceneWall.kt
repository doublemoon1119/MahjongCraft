package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene

/**
 * 示意牌牆的狀態。每面 17 墩、上下兩層，從開門的位置往左依序摸走，每墩先摸上層。
 *
 * @property drawnTiles 已被摸走的張數。
 * @property openingSide 開門的那一面，從鏡頭這一側開始往左數，鏡頭這一側是 0。
 * @property openingStack 開門那一面從右端數來有幾墩留在缺口右邊。
 * @property reservedStacks 缺口右邊的王牌有幾墩。王牌往缺口移開一段距離，最靠近缺口的上層牌放到旁邊的下層。
 * @property indicatorFace 王牌中翻開的指示牌，在缺口往右數的第三墩上層。沒有翻開時為 null。
 */
internal data class GuideSceneWall(
    val drawnTiles: Int,
    val openingSide: Int = 0,
    val openingStack: Int = 0,
    val reservedStacks: Int = 0,
    val indicatorFace: String? = null,
) {
    /** 還在牌牆中的牌。 */
    fun tiles(): List<Tile> {
        val totalStacks = SIDES * STACKS_PER_SIDE
        val opening = openingSide * STACKS_PER_SIDE + openingStack
        return (drawnTiles until totalStacks * LAYERS).map { drawOrder ->
            val stack = drawOrder / LAYERS
            val isUpper = drawOrder % LAYERS == 0
            val stacksFromOpening = totalStacks - stack
            val isReserved = stacksFromOpening <= reservedStacks
            val isSplit = isReserved && isUpper && stacksFromOpening == 1
            val position = (opening + stack + if (isSplit) 1 else 0) % totalStacks
            Tile(
                side = position / STACKS_PER_SIDE,
                stack = position % STACKS_PER_SIDE,
                layer = if (isUpper && !isSplit) 1 else 0,
                isReserved = isReserved,
                face = indicatorFace?.takeIf { isReserved && isUpper && stacksFromOpening == INDICATOR_STACK },
            )
        }
    }

    /**
     * 牌牆中的一張牌。
     *
     * @property side 在哪一面，與 [openingSide] 的算法相同。
     * @property stack 從那一面的右端數來第幾墩，從 0 開始。
     * @property layer 下層是 0，上層是 1。
     * @property isReserved 是否屬於王牌。
     * @property face 翻開的牌面資源鍵。牌面朝下時為 null。
     */
    data class Tile(val side: Int, val stack: Int, val layer: Int, val isReserved: Boolean, val face: String?)

    companion object {
        /** 牌牆的面數。 */
        const val SIDES: Int = 4

        /** 每面的墩數。 */
        const val STACKS_PER_SIDE: Int = 17

        /** 每墩的層數。 */
        const val LAYERS: Int = 2

        /** 王牌往缺口移開的距離，以墩為單位。 */
        const val RESERVED_GAP_STACKS: Double = 1.5

        /** 指示牌在缺口往右數的第幾墩。 */
        const val INDICATOR_STACK: Int = 3
    }
}
