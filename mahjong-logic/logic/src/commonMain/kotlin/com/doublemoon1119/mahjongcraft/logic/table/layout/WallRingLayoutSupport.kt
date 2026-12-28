package com.doublemoon1119.mahjongcraft.logic.table.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile

/**
 * 內建規則共用的環狀牌牆排列邏輯：牌牆由莊家面起順時針排成數面，各面墩數由規則決定，可以不同。
 *
 * - [TileWallPosition.side] 是從莊家面起順時針數的牌牆面序號，也就是數墩與摸牌前進的方向：四面時依序是莊家、上家、對家、下家面前。
 * - 骰子點數是從莊家往下家的方向（逆時針）數，與面序號的方向相反，用 [sideCountedFromDealer] 換算。
 *
 * 採用環狀牌牆的規則（例如日本麻將四人與三人、台灣麻將）的 [TileWallLayout] 實作可重用同一段墩位運算，
 * 各規則只需提供自己每面的墩數與保留區墩數，例如每面 17 墩，或 108 張排成 14、13、14、13 墩。它是選用的輔助，不是 [TileWallLayout] 本身的契約，因為並非
 * 所有規則都採用這種牌牆形狀。
 */
object WallRingLayoutSupport {
    /** 四人麻將的牌牆面數。 */
    const val FOUR_SIDE_COUNT = 4

    /** 每墩的層數。 */
    private const val LAYERS_PER_STACK = 2

    /** 四面牌牆相對莊家的擺放，依面序號是莊家面前、左側、對側與右側，換莊時跟著莊家轉。 */
    val FOUR_SIDE_ARRANGEMENT: TileWallSideArrangement = TileWallSideArrangement(
        reference = TileWallSideReference.DEALER,
        quarterTurns = listOf(0, 3, 2, 1),
    )

    /**
     * 以莊家為一，往下家的方向（逆時針）數到 [count] 時的牌牆面序號。適用於每位玩家面前各有一面牌牆的規則。
     *
     * 例如四面時數到 2 是下家面前的牌牆，面序號為 3。
     *
     * @param count 要數的數目，通常是骰子總點數。數完一圈後繼續數。
     * @param sideCount 牌牆面數。
     * @return 可用於 [WallOpening.wallSideOffsetFromDealer] 的面序號。
     * @throws IllegalArgumentException [count] 或 [sideCount] 不是正數時拋出。
     */
    fun sideCountedFromDealer(count: Int, sideCount: Int = FOUR_SIDE_COUNT): Int {
        require(count > 0) { "The count must be positive: $count" }
        require(sideCount > 0) { "The side count must be positive: $sideCount" }
        return (1 - count).mod(sideCount)
    }

    /**
     * 依 [sideStackCounts] 與 [reservedWallStacks] 排列牌牆。
     *
     * - 全域墩序號依面的順序接續：先是第一面的墩，接著第二面，以此類推。
     * - 規則保留區從開門缺口本身開始往右連續數 [reservedWallStacks] 墩。往右即全域墩序號遞減，
     *   跨面時繞到前一面的最右墩。
     * - 一般摸牌區緊接在保留區另一端之後，往左（全域墩序號遞增）繞完剩餘墩數，最後回到缺口右側。
     * - 建牌填入順序（哪個索引對應哪面哪墩哪層）與墩內摸牌順序（上層先或下層先）都是內部慣例。
     *   牌組進入此函式前已完成洗牌，不影響公平性。
     *
     * @throws IllegalArgumentException 當 [sideStackCounts] 是空的或含不是正數的墩數、[shuffledTiles] 張數與總墩數不吻合、
     * [opening] 超出面數或該面墩數範圍，或 [reservedWallStacks] 不在 0 到總墩數之間時拋出。
     * @param shuffledTiles 已洗牌、包含完整牌牆的牌張列表。
     * @param opening 規則決定的開門面與墩數。
     * @param sideStackCounts 每面牌牆的墩數，依面的順序排列。清單長度就是牌牆面數，與 [TileWallLayout.sideStackCounts] 相同。
     * @param reservedWallStacks 從開門缺口開始保留為規則區的連續墩數，介於 0 到總墩數。
     * @return 一般摸牌順序、保留牌與所有牌的結構座標。
     */
    fun resolve(
        shuffledTiles: List<IdentifiedTile>,
        opening: WallOpening,
        sideStackCounts: List<Int>,
        reservedWallStacks: Int,
    ): TileWallLayoutResult {
        require(sideStackCounts.isNotEmpty() && sideStackCounts.all { it > 0 }) {
            "Every wall side needs a positive stack count: $sideStackCounts"
        }
        val sideCount = sideStackCounts.size
        val sideStarts = sideStackCounts.runningFold(0, Int::plus)
        val totalStacks = sideStarts.last()
        val totalTiles = totalStacks * LAYERS_PER_STACK
        require(shuffledTiles.size == totalTiles) {
            "Wall layout requires exactly $totalTiles tiles for $sideStackCounts stacks per side, got ${shuffledTiles.size}"
        }
        require(reservedWallStacks in 0..totalStacks) {
            "Reserved wall stacks must be between 0 and $totalStacks, got $reservedWallStacks"
        }
        require(opening.wallSideOffsetFromDealer < sideCount) {
            "Wall side offset ${opening.wallSideOffsetFromDealer} exceeds side count $sideCount"
        }
        val openingSideStacks = sideStackCounts[opening.wallSideOffsetFromDealer]
        require(opening.stacksFromRight <= openingSideStacks) {
            "Stacks from right ${opening.stacksFromRight} exceeds the $openingSideStacks stacks of side ${opening.wallSideOffsetFromDealer}"
        }

        val stacks: List<List<IdentifiedTile>> = (0 until totalStacks).map { globalStack ->
            val base = globalStack * LAYERS_PER_STACK
            shuffledTiles.subList(base, base + LAYERS_PER_STACK)
        }

        // 開門缺口右側緊鄰的墩（一基底 stacksFromRight 轉零基底）。
        val breakGlobalStack = sideStarts[opening.wallSideOffsetFromDealer] + (opening.stacksFromRight - 1)

        val reservedWallGlobalStacks = (0 until reservedWallStacks).map { offset ->
            floorMod(breakGlobalStack - offset, totalStacks)
        }
        val drawWallGlobalStacks = (1..(totalStacks - reservedWallStacks)).map { offset ->
            floorMod(breakGlobalStack + offset, totalStacks)
        }

        // 兩份清單在這裡完成規則上的摸牌分區；是否把保留牌放在獨立實體區域由後續 layout policy
        // 決定，這個通用 helper 不賦予日麻王牌的物理語意。
        val reservedWallTiles = reservedWallGlobalStacks.flatMap { stacks[it].asReversed() }
        val drawOrder = drawWallGlobalStacks.flatMap { stacks[it].asReversed() }

        val structure = buildMap {
            for (side in 0 until sideCount) {
                for (stack in 0 until sideStackCounts[side]) {
                    stacks[sideStarts[side] + stack].forEachIndexed { layer, tile ->
                        put(tile.id, TileWallPosition(side, stack, layer))
                    }
                }
            }
        }

        return TileWallLayoutResult(drawOrder, reservedWallTiles, structure)
    }

    /**
     * 恆為非負餘數的取模，處理往回數保留區時可能產生的負值。
     *
     * @param value 要取模的整數。
     * @param modulus 正的模數。
     * @return 位於 `0 until modulus` 的餘數。
     */
    private fun floorMod(value: Int, modulus: Int): Int = ((value % modulus) + modulus) % modulus
}
