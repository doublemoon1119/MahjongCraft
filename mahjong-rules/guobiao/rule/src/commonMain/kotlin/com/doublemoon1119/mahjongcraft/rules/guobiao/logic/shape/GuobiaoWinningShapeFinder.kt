package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandDecomposer
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandDecomposition
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces

/** 列舉一手牌的全部和牌拆法。只看牌型，不判斷番數。 */
internal object GuobiaoWinningShapeFinder {
    /**
     * 列舉手牌加上和牌張後的全部拆法。
     *
     * 結果不受 [standingTiles] 與 [exposedGroups] 的排列順序影響。
     *
     * @param standingTiles 不含和牌張與副露的手牌。
     * @param winningTile 和牌張。
     * @param exposedGroups 已宣告的副露，包含暗槓。
     * @param isTsumo 是否自摸。別人打出的牌完成的刻子不算暗刻。
     * @return 全部拆法。張數不符或牌型不完整時為空。
     */
    fun find(
        standingTiles: List<Tile>,
        winningTile: Tile,
        exposedGroups: List<GuobiaoHandGroup>,
        isTsumo: Boolean,
    ): List<GuobiaoWinningShape> {
        val tiles = standingTiles + winningTile
        if (tiles.size != FULL_HAND_SIZE - exposedGroups.size * 3) return emptyList()
        val specialShapes = if (exposedGroups.isEmpty()) findSpecialShapes(tiles) else emptyList()
        val standardShapes = StandardHandDecomposer.decompose(
            handTiles = standingTiles,
            winningTile = winningTile,
            exposedMeldCount = exposedGroups.size,
            targetMelds = 4,
        ).map { decomposition ->
            grouped(
                decomposition = decomposition,
                winningTile = winningTile,
                exposedGroups = exposedGroups,
                knittedStraight = emptyList(),
                isTsumo = isTsumo,
            )
        }
        val knittedShapes = findKnittedStraights(
            tiles = tiles,
            winningTile = winningTile,
            exposedGroups = exposedGroups,
            isTsumo = isTsumo,
        )
        return (specialShapes + standardShapes + knittedShapes).distinct()
    }

    /**
     * 判斷不能有副露的特殊牌型。
     *
     * @param tiles 包含和牌張的十四張牌。
     * @return 成立的特殊牌型。
     */
    private fun findSpecialShapes(tiles: List<Tile>): List<GuobiaoWinningShape> {
        val kinds = tiles.toSet()
        return buildList {
            if (tiles.groupingBy { it }.eachCount().values.all { it % 2 == 0 }) add(GuobiaoWinningShape.SevenPairs)
            if (kinds == GuobiaoTileFaces.ORPHANS) add(GuobiaoWinningShape.ThirteenOrphans)
            val numbers = kinds.filterIsInstance<Tile.Numeric>()
            if (kinds.size == FULL_HAND_SIZE && GuobiaoTileFaces.KNITTED_STRAIGHTS.any { it.containsAll(numbers) }) {
                add(GuobiaoWinningShape.HonorsAndKnittedTiles)
            }
        }
    }

    /**
     * 列舉組合龍加一副牌與雀頭的拆法。
     *
     * 和牌張可能屬於組合龍，也可能屬於其餘的牌。兩種都成立時都列出。
     *
     * @param tiles 包含和牌張的手牌，不含副露。
     * @param winningTile 和牌張。
     * @param exposedGroups 已宣告的副露。
     * @param isTsumo 是否自摸。
     * @return 全部組合龍拆法。
     */
    private fun findKnittedStraights(
        tiles: List<Tile>,
        winningTile: Tile,
        exposedGroups: List<GuobiaoHandGroup>,
        isTsumo: Boolean,
    ): List<GuobiaoWinningShape.Grouped> {
        if (exposedGroups.size > 1) return emptyList()
        return GuobiaoTileFaces.KNITTED_STRAIGHTS.filter { tiles.containsAll(it) }.flatMap { straight ->
            val rest = tiles.toMutableList().apply { straight.forEach { remove(it) } }
            // 最後一張只用來符合拆牌函式的輸入，和牌張不在其餘的牌裡時，它完成的位置沒有意義。
            val completedByStraight = if (winningTile in straight) {
                decomposeRest(rest.dropLast(1), rest.last(), exposedGroups).map { it.copy(winningGroupIndex = null) }.distinct().map { decomposition ->
                    GuobiaoWinningShape.Grouped(
                        groups = (exposedGroups + decomposition.groups.map(::concealedGroup)).sortedWith(GROUP_ORDER),
                        pair = decomposition.pair,
                        knittedStraight = straight,
                        completion = GuobiaoWinCompletion.Other,
                    )
                }
            } else {
                emptyList()
            }
            val completedByRest = if (winningTile in rest) {
                decomposeRest(rest - winningTile, winningTile, exposedGroups).map { decomposition ->
                    grouped(
                        decomposition = decomposition,
                        winningTile = winningTile,
                        exposedGroups = exposedGroups,
                        knittedStraight = straight,
                        isTsumo = isTsumo,
                    )
                }
            } else {
                emptyList()
            }
            completedByStraight + completedByRest
        }
    }

    /**
     * 拆解組合龍以外的牌。
     *
     * @param tiles 不含 [lastTile] 的其餘手牌。
     * @param lastTile 最後加入的牌。
     * @param exposedGroups 已宣告的副露。
     * @return 一副牌加雀頭的全部拆法。
     */
    private fun decomposeRest(
        tiles: List<Tile>,
        lastTile: Tile,
        exposedGroups: List<GuobiaoHandGroup>,
    ): List<StandardHandDecomposition> = StandardHandDecomposer.decompose(
        handTiles = tiles,
        winningTile = lastTile,
        exposedMeldCount = exposedGroups.size,
        targetMelds = 1,
    )

    /**
     * 將標準拆法與副露合併成一種和牌拆法。
     *
     * @param decomposition 手中牌的拆法。
     * @param winningTile 和牌張。
     * @param exposedGroups 已宣告的副露。
     * @param knittedStraight 組合龍的九張牌。一般型為空。
     * @param isTsumo 是否自摸。
     * @return 合併後的拆法。
     */
    private fun grouped(
        decomposition: StandardHandDecomposition,
        winningTile: Tile,
        exposedGroups: List<GuobiaoHandGroup>,
        knittedStraight: List<Tile.Numeric>,
        isTsumo: Boolean,
    ): GuobiaoWinningShape.Grouped {
        val winningIndex = decomposition.winningGroupIndex
        val concealedGroups = decomposition.groups.mapIndexed { index, group ->
            concealedGroup(group).copy(isConcealed = isTsumo || index != winningIndex)
        }
        return GuobiaoWinningShape.Grouped(
            groups = (exposedGroups + concealedGroups).sortedWith(GROUP_ORDER),
            pair = decomposition.pair,
            knittedStraight = knittedStraight,
            completion = completionOf(winningIndex?.let(decomposition.groups::get), winningTile),
        )
    }

    /**
     * 將手中的一副牌轉為暗的組合。
     *
     * @param group 手中的順子或刻子。
     * @return 沒有開槓的暗組合。
     */
    private fun concealedGroup(group: StandardHandGroup): GuobiaoHandGroup = GuobiaoHandGroup(
        group = group,
        isKong = false,
        isConcealed = true,
    )

    /**
     * 判斷和牌張完成的位置。
     *
     * @param group 和牌張完成的組合。為 null 時完成雀頭。
     * @param winningTile 和牌張。
     * @return 完成的位置。
     */
    private fun completionOf(group: StandardHandGroup?, winningTile: Tile): GuobiaoWinCompletion = when (group) {
        null -> GuobiaoWinCompletion.Pair
        is StandardHandGroup.Triplet -> GuobiaoWinCompletion.Other
        is StandardHandGroup.Sequence -> when {
            winningTile == group.tiles[1] -> GuobiaoWinCompletion.Closed
            group.first.value == 1 && winningTile == group.tiles.last() -> GuobiaoWinCompletion.Edge
            group.first.value == 7 && winningTile == group.first -> GuobiaoWinCompletion.Edge
            else -> GuobiaoWinCompletion.Other
        }
    }

    /** 組合的固定排序，讓副露順序不影響結果。 */
    private val GROUP_ORDER: Comparator<GuobiaoHandGroup> = compareBy(
        { GuobiaoTileFaces.indexOf(it.group.tiles.first()) },
        { it.group is StandardHandGroup.Triplet },
        { it.isKong },
        { it.isConcealed },
    )

    /** 沒有副露時，包含和牌張的手牌張數。 */
    private const val FULL_HAND_SIZE: Int = 14
}
