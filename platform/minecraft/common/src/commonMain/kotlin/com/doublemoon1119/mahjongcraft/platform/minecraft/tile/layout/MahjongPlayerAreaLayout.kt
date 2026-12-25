package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.meldDisplayDirection
import kotlin.uuid.Uuid
/**
 * 一位玩家牌區每張牌的最終位置：立牌、摸牌位、副露與移出的牌。
 *
 * 只依桌子位置、座位、規則的桌面牌位配置與牌區內容計算，不涉及動畫與世界物件。呈現端照這份結果擺放與播放動畫。手牌平移、
 * 副露與移出牌列都在這裡計算，所有需要手牌位置的呈現都使用 [handShift]，自動測試也用同一份結果檢查牌與牌之間不會重疊。
 */
object MahjongPlayerAreaLayout {
    /**
     * 計算一位玩家牌區的最終位置。
     *
     * @param input 桌子位置、座位、配置與牌區內容。
     * @return 每張牌的最終位置。
     */
    fun compute(input: MahjongPlayerAreaLayoutInput): MahjongPlayerAreaLayoutResult {
        val plan = plan(
            tileLayout = input.tileLayout,
            wall = input.wallClearance,
            others = input.otherSeatTiles,
            melds = input.melds,
            setAsideTileCount = input.setAsideTileIds.size,
            standingTileCount = input.standingTileIds.size,
            playerCount = input.seatLayout.playerCount,
        )
        // 只有全部立牌已公開平放或牌序本來就公開時才使用玩家牌序；仍有隱藏或直立牌時不洩漏私人排序。還沒理過的牌依補進順序接在最右邊，牌序公開時也一樣。
        // 沿用已經擺出的順序的牌先排，那個順序全桌都看得到。
        val faceUpIds = input.tilePoseStates.filter { it.pose == TilePose.FACE_UP }.mapTo(mutableSetOf()) { it.tileId }
        val unsorted = input.unsortedTileIds.filter { it in input.standingTileIds }
        val settled = input.settledOrderTileIds.filter { it in input.standingTileIds }
        val standingOrder = when {
            input.standingOrderPublic -> input.standingTileIds - unsorted.toSet() + unsorted
            settled.isEmpty() && input.standingTileIds.all { it in faceUpIds } -> input.standingTileIds
            else -> settled + PublicHandOrder.arrange(input.standingTileIds - settled.toSet() - unsorted.toSet()) + (unsorted - settled.toSet())
        }
        val standing = standingOrder.mapIndexed { orderIndex, tileId ->
            MahjongAreaTilePlacement(
                tileId = tileId,
                placement = MahjongTileTableLayout.handPlacement(
                    controllerX = input.controllerX,
                    controllerY = input.controllerY,
                    controllerZ = input.controllerZ,
                    tableFacing = input.tableFacing,
                    seatLayout = input.seatLayout,
                    tileLayout = input.tileLayout,
                    seatIndex = input.seatIndex,
                    handSize = input.standingTileIds.size,
                    tileIndex = input.standingTileIds.size - 1 - orderIndex,
                    handShift = plan.handShift,
                ),
                footprint = if (input.tilePoseStates.any { it.tileId == tileId && it.pose != TilePose.UPRIGHT }) MahjongTileFootprint.LYING else MahjongTileFootprint.STANDING,
                alongOffsetFromCorner = null,
            )
        }
        val drawnSlot = MahjongTileTableLayout.drawnTilePlacement(
            controllerX = input.controllerX,
            controllerY = input.controllerY,
            controllerZ = input.controllerZ,
            tableFacing = input.tableFacing,
            seatLayout = input.seatLayout,
            tileLayout = input.tileLayout,
            seatIndex = input.seatIndex,
            standingTileCount = input.standingTileIds.size,
            handShift = plan.handShift,
        )

        fun place(tileId: Uuid, tile: PlannedTile, isFaceDown: Boolean) = MahjongAreaTilePlacement(
            tileId = tileId,
            placement = MahjongTileTableLayout.areaTilePlacement(
                controllerX = input.controllerX,
                controllerY = input.controllerY,
                controllerZ = input.controllerZ,
                tableFacing = input.tableFacing,
                seatLayout = input.seatLayout,
                seatIndex = input.seatIndex,
                x = tile.x,
                y = tile.y,
                z = tile.z,
                isSidewaysTile = tile.isSideways,
            ),
            footprint = if (tile.isSideways) MahjongTileFootprint.LYING_SIDEWAYS else MahjongTileFootprint.LYING,
            alongOffsetFromCorner = MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - tile.x,
            isFaceDown = isFaceDown,
        )

        val melds = input.melds.mapIndexed { meldIndex, meld ->
            plan.meldTiles[meldIndex].map { tile ->
                val tileId = requireNotNull(tile.tileId) { "Meld tiles carry their identifiers" }
                place(tileId, tile, meld.isFaceDown(tileId))
            }
        }
        val setAside = input.setAsideTileIds.mapIndexed { index, tileId -> place(tileId, plan.setAsideTiles[index], isFaceDown = false) }
        return MahjongPlayerAreaLayoutResult(
            handShift = plan.handShift,
            standing = standing,
            drawnSlot = drawnSlot,
            melds = melds,
            setAside = setAside,
        )
    }

    /**
     * 立牌與摸牌位整排的平移。需要手牌位置但不需要整個牌區的呈現（例如發牌、胡牌、流局攤牌）用它，與 [compute] 結果一致。
     *
     * 摸牌位一律預留，不論目前有沒有摸到的牌，所以摸牌與打牌時手牌不移動，只有立牌張數、副露、移出的牌改變或牌牆讓出空間時才重新平移。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param wallClearance 從這個座位看出去，牌牆在這一局剩下時間裡可能佔到的範圍。沒有實體牌牆時為 null。
     * @param otherSeatTiles 其他座位的副露與移出的牌，由 [MahjongTableAreaLayout.obstaclesBySeat] 算出。
     * @param melds 依宣告順序排列的副露。
     * @param setAsideTileCount 接在副露後面的移出牌張數。
     * @param standingTileCount 立牌張數，不含摸牌位。
     * @param playerCount 本局玩家人數，決定被鳴的牌橫放的位置。
     * @return 往玩家左手邊平移的距離，負值往右手邊。
     */
    fun handShift(
        tileLayout: TableTileLayoutProfile,
        wallClearance: MahjongSeatWallClearance?,
        otherSeatTiles: MahjongSeatAreaObstacles,
        melds: List<MahjongMeldTileGroup>,
        setAsideTileCount: Int,
        standingTileCount: Int,
        playerCount: Int,
    ): Double = plan(tileLayout, wallClearance, otherSeatTiles, melds, setAsideTileCount, standingTileCount, playerCount).handShift

    /**
     * 副露與移出的牌在座位局部座標中的位置，給 [MahjongTableAreaLayout] 算其他座位要避開的範圍。
     *
     * @return 每張牌的局部中心與是否橫放。
     */
    @Suppress("LongParameterList")
    internal fun areaTiles(
        tileLayout: TableTileLayoutProfile,
        wallClearance: MahjongSeatWallClearance?,
        otherSeatTiles: MahjongSeatAreaObstacles,
        melds: List<MahjongMeldTileGroup>,
        setAsideTileCount: Int,
        standingTileCount: Int,
        playerCount: Int,
    ): List<AreaTileFootprint> = plan(tileLayout, wallClearance, otherSeatTiles, melds, setAsideTileCount, standingTileCount, playerCount).let { plan ->
        (plan.meldTiles.flatten() + plan.setAsideTiles).map { AreaTileFootprint(x = it.x, z = it.z, isSideways = it.isSideways) }
    }

    /**
     * 依配置排出副露、移出的牌與手牌平移。
     *
     * @return 以局部座標表示的排法。
     */
    @Suppress("LongParameterList")
    private fun plan(
        tileLayout: TableTileLayoutProfile,
        wall: MahjongSeatWallClearance?,
        others: MahjongSeatAreaObstacles,
        melds: List<MahjongMeldTileGroup>,
        setAsideTileCount: Int,
        standingTileCount: Int,
        playerCount: Int,
    ): AreaPlan {
        val size = tileLayout.tileSize
        val handBand = MahjongTileTableLayout.handRowBand(size)
        val handSpan = MahjongTileTableLayout.rowSpan(wall, handBand.left, handBand.right, others, size)
        // 副露整組移動，不拆開；移出的牌每張各自成為一項，可以只移走後面幾張。
        val items = melds.mapIndexed { index, meld -> AreaItem(meldGroup(meld, tileLayout, playerCount), meldIndex = index) } +
            List(setAsideTileCount) { AreaItem(listOf(PlannedSlot(tileId = null, isSideways = false, size = size)), meldIndex = null) }
        val placed = when (tileLayout.meldArea) {
            TableMeldArea.CORNER -> cornerPlan(
                items = items,
                size = size,
                standingTileCount = standingTileCount,
                handSpan = handSpan,
                wall = wall,
                blockers = wall?.footprints.orEmpty() + others.footprints + listOfNotNull(scatteredRiver(tileLayout, wall)),
            )
            TableMeldArea.BETWEEN_WALL_AND_HAND -> frontPlan(items, tileLayout, wall, others, standingTileCount, handSpan)
        }
        return AreaPlan(
            handShift = placed.handShift,
            meldTiles = melds.indices.map { meldIndex -> placed.tilesByItem[meldIndex] },
            setAsideTiles = placed.tilesByItem.drop(melds.size).flatten(),
        )
    }

    /**
     * 桌角副露：從桌角往手牌方向排開，貼齊桌緣。手牌碰到桌角區時往左讓。牌牆伸進桌角時（例如斜擺或超出轉角的牌牆），整個桌角區
     * 從桌角往手牌方向讓開，見 [cornerStart]。
     *
     * 排成一列時手牌放不下，依序改用下面的排法，用第一個手牌放得下的：
     * 1. 從最後面的項目起（先是移出的牌，再來是最後宣告的副露），逐項移到副露前面（靠桌子中央）的第二列，第二列從桌角起排；
     * 2. 第二列會碰到牌牆、其他座位的牌或散放的牌河時不用第二列，改從最後面的項目起逐項疊在自己的牌上面。
     *
     * 都放不下時用手牌最寬鬆的排法。
     *
     * @param items 依序從桌角排起的項目：副露依宣告順序，接著是移出的牌。
     * @param size 牌的尺寸。
     * @param standingTileCount 站立的手牌張數。
     * @param handSpan 手牌列可用的範圍。
     * @param wall 從這個座位看出去，牌牆在這一局剩下時間裡可能佔到的範圍。沒有實體牌牆時為 null。
     * @param blockers 第二列要避開的牌牆、其他座位的牌與散放的牌河。
     * @return 以局部座標表示的排法。
     */
    @Suppress("LongParameterList")
    private fun cornerPlan(
        items: List<AreaItem>,
        size: MahjongTileSize,
        standingTileCount: Int,
        handSpan: RowSpan,
        wall: MahjongSeatWallClearance?,
        blockers: List<SeatWallFootprint>,
    ): PlacedItems {
        val start = cornerStart(items, size, wall)
        val candidates = buildList {
            add(cornerArrangement(items, size, start, bottomCount = items.size, secondRow = true))
            (items.size - 1 downTo 1).forEach { add(cornerArrangement(items, size, start, bottomCount = it, secondRow = true)) }
            (items.size - 1 downTo 1).forEach { add(cornerArrangement(items, size, start, bottomCount = it, secondRow = false)) }
        }.filterNotNull().filter { arrangement -> arrangement.secondRowTiles.none { it.overlapsAny(blockers) } }
        val evaluated = candidates.map { arrangement ->
            val handShift = cornerHandShift(size, arrangement.width, standingTileCount, handSpan)
            arrangement to handShift
        }
        val (chosen, handShift) = evaluated.firstOrNull { (_, shift) -> handFits(size, standingTileCount, shift, handSpan) }
            ?: evaluated.maxBy { (_, shift) -> handLeftMargin(size, standingTileCount, shift, handSpan) }
        return PlacedItems(handShift = handShift, tilesByItem = chosen.tilesByItem)
    }

    /**
     * 桌角區從桌角往手牌方向讓開的距離：貼齊桌緣那一列碰得到的牌牆牌，最靠手牌那一側再留 [MahjongTileTableLayout.handCornerGap]。
     *
     * @param items 依序從桌角排起的項目。
     * @param size 牌的尺寸。
     * @param wall 從這個座位看出去的牌牆範圍。沒有實體牌牆時為 null。
     * @return 讓開的距離。牌牆沒有伸進桌角時為 `0`。
     */
    private fun cornerStart(items: List<AreaItem>, size: MahjongTileSize, wall: MahjongSeatWallClearance?): Double {
        if (wall == null || items.isEmpty()) return 0.0
        val depth = cornerRow(items, size, start = 0.0, depthOffset = 0.0, y = 0.0).tiles.flatten().maxOf { it.depthFromEdge() }
        val edge = MahjongTileTableLayout.MELD_NEAR_EDGE_LINE
        val span = MahjongTileTableLayout.rowSpan(wall, nearZ = edge - depth, farZ = edge, size = size)
        return (MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - span.right).coerceAtLeast(0.0)
    }

    /**
     * 桌角的一種排法：前 [bottomCount] 項貼齊桌緣排成一列，其餘的排到第二列，或疊在第一列上面。
     *
     * @param items 依序從桌角排起的項目。
     * @param size 牌的尺寸。
     * @param start 各列從桌角讓開的距離。
     * @param bottomCount 貼齊桌緣排在第一列的項目數。
     * @param secondRow 其餘項目排到第二列時為 true，疊在第一列上面時為 false。
     * @return 排法。往上疊時有一項比第一列還寬、疊不上去，回傳 null。
     */
    private fun cornerArrangement(items: List<AreaItem>, size: MahjongTileSize, start: Double, bottomCount: Int, secondRow: Boolean): CornerArrangement? {
        val bottom = cornerRow(items.take(bottomCount), size, start, depthOffset = 0.0, y = 0.0)
        val rest = items.drop(bottomCount)
        if (rest.isEmpty()) return CornerArrangement(bottom.tiles, secondRowTiles = emptyList(), width = bottom.width)
        if (secondRow) {
            val depth = bottom.tiles.flatten().maxOfOrNull { it.depthFromEdge() }?.plus(size.padding) ?: 0.0
            val second = cornerRow(rest, size, start, depthOffset = depth, y = 0.0)
            return CornerArrangement(bottom.tiles + second.tiles, secondRowTiles = second.tiles.flatten(), width = maxOf(bottom.width, second.width))
        }
        val layers = stackLayers(rest, size, bottom.width - start) ?: return null
        val stacked = layers.flatMapIndexed { layerIndex, layer -> cornerRow(layer, size, start, depthOffset = 0.0, y = (layerIndex + 1) * stackLayerHeight(size)).tiles }
        return CornerArrangement(bottom.tiles + stacked, secondRowTiles = emptyList(), width = bottom.width)
    }

    /**
     * 從桌角往手牌方向排一列。
     *
     * @param items 由右到左依序排的項目。
     * @param size 牌的尺寸。
     * @param start 整列從桌角讓開的距離。
     * @param depthOffset 整列往桌心推的距離。
     * @param y 整列離桌面的高度。
     * @return 每項的牌與整列從桌角算起的寬度，含讓開的距離。
     */
    private fun cornerRow(items: List<AreaItem>, size: MahjongTileSize, start: Double, depthOffset: Double, y: Double): CornerRow {
        var cursor = start
        val placed = items.mapIndexed { index, item ->
            if (index > 0) cursor += gapBetween(items[index - 1], item, MahjongTileTableLayout.meldGroupGap(size))
            val tiles = mutableListOf<PlannedTile>()
            val addedBeside = mutableListOf<PlannedTile>()
            var sidewaysCursor: Double? = null
            item.slots.forEach { slot ->
                if (slot.isAddedBeside) {
                    // 加槓補上的牌疊在原本橫放牌靠桌子中心那一側，不佔用額外的橫向格位，排在該組最後。
                    val besideCursor = requireNotNull(sidewaysCursor) { "An added kan needs a sideways tile" }
                    addedBeside += cornerTile(slot, besideCursor, depthOffset + MahjongTileTableLayout.addedKanDepthOffset(size), y)
                    return@forEach
                }
                val halfWidth = slot.alongWidth / 2.0
                cursor += halfWidth
                tiles += cornerTile(slot, cursor, depthOffset, y)
                if (slot.isSideways) sidewaysCursor = cursor
                cursor += halfWidth + size.padding
            }
            tiles + addedBeside
        }
        return CornerRow(tiles = placed, width = cursor)
    }

    /**
     * 把項目分層疊在一列上面：每層從同一端排起，排不下時往上加一層，每層都不超出底下那一列。
     *
     * @param items 依序要疊的項目。
     * @param size 牌的尺寸。
     * @param baseWidth 底下那一列的寬度。
     * @return 每層的項目。有一項比底下那一列還寬時為 null。
     */
    private fun stackLayers(items: List<AreaItem>, size: MahjongTileSize, baseWidth: Double): List<List<AreaItem>>? {
        val layers = mutableListOf(mutableListOf<AreaItem>())
        var cursor = 0.0
        items.forEach { item ->
            val current = layers.last()
            val gap = current.lastOrNull()?.let { gapBetween(it, item, MahjongTileTableLayout.meldGroupGap(size)) } ?: 0.0
            if (current.isNotEmpty() && cursor + gap + item.width > baseWidth + LAYOUT_EPSILON) {
                layers += mutableListOf(item)
                cursor = item.width
            } else {
                current += item
                cursor += gap + item.width
            }
            if (item.width > baseWidth + LAYOUT_EPSILON) return null
        }
        return layers
    }

    /**
     * 手牌讓開桌角區所需的平移。
     *
     * @param size 牌的尺寸。
     * @param rowWidth 桌角各列從桌角算起最寬的寬度。沒有牌時為 0。
     * @param standingTileCount 立牌張數。
     * @param handSpan 手牌那一列可用的範圍。
     * @return 往玩家左手邊平移的距離。
     */
    private fun cornerHandShift(size: MahjongTileSize, rowWidth: Double, standingTileCount: Int, handSpan: RowSpan): Double {
        val rightLimit = if (rowWidth > 0.0) {
            minOf(handSpan.right, MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - rowWidth - MahjongTileTableLayout.handCornerGap(size))
        } else {
            handSpan.right
        }
        return MahjongTileTableLayout.fitHandShift(size, standingTileCount, RESERVE_DRAWN_SLOT, handSpan.left, rightLimit)
    }

    /** 平移後的手牌左端是否在可用範圍內。 */
    private fun handFits(size: MahjongTileSize, standingTileCount: Int, handShift: Double, handSpan: RowSpan): Boolean = handLeftMargin(size, standingTileCount, handShift, handSpan) >= -LAYOUT_EPSILON

    /** 平移後的手牌左端離可用範圍左界的距離，負值代表超出。 */
    private fun handLeftMargin(size: MahjongTileSize, standingTileCount: Int, handShift: Double, handSpan: RowSpan): Double = MahjongTileTableLayout.handRowEdges(size, standingTileCount, RESERVE_DRAWN_SLOT).left - handShift - handSpan.left

    /**
     * 牌牆與手牌之間的副露：先宣告的在右邊，整列對齊立牌（不含摸牌位）的中心，超出可用範圍時往內收。可用範圍不碰到牌牆，
     * 也不伸進左右兩家的副露列。碰到左邊界線前先縮小組間縫隙。
     *
     * 仍放不下的項目（先是移出的牌，再來是最後宣告的副露）依序改用下面的排法，用第一個手牌放得下的：
     * 1. 排到副露列前面（靠桌子中央）的第二列，第二列不碰到牌牆、其他座位的牌與散放的牌河，也不伸進左右兩家的副露列；
     * 2. 排到手牌那一列的右手邊貼齊桌緣，手牌往左讓；
     * 3. 疊在副露列上面。
     *
     * @return 以局部座標表示的排法。
     */
    @Suppress("LongParameterList", "LongMethod")
    private fun frontPlan(
        items: List<AreaItem>,
        tileLayout: TableTileLayoutProfile,
        wall: MahjongSeatWallClearance?,
        others: MahjongSeatAreaObstacles,
        standingTileCount: Int,
        handSpan: RowSpan,
    ): PlacedItems {
        val size = tileLayout.tileSize
        val rowZ = MahjongTileTableLayout.frontMeldRowZ(size)
        val halfDepth = size.height / 2.0
        val river = scatteredRiver(tileLayout, wall)
        val frontSpan = frontRowSpan(wall, MahjongSeatAreaObstacles.EMPTY, river, rowZ, size)

        fun totalWidth(count: Int, gap: Double) = (0 until count).sumOf { index ->
            items[index].width + size.padding + if (index > 0) gapBetween(items[index - 1], items[index], gap) else 0.0
        }

        val available = frontSpan.right - frontSpan.left
        val groupGap = MahjongTileTableLayout.meldGroupGap(size)
        var gap = groupGap
        var frontCount = items.size
        if (totalWidth(frontCount, gap) > available) {
            val gapCount = (1 until items.size).count { gapBetween(items[it - 1], items[it], 1.0) > 0.0 }
            val excess = totalWidth(frontCount, gap) - available
            gap = if (gapCount > 0) (gap - excess / gapCount).coerceAtLeast(size.padding) else gap
            while (frontCount > 0 && totalWidth(frontCount, gap) > available) frontCount--
        }

        val overflows = frontCount < items.size
        // 全部放得下時整列對齊立牌的中心，超出可用範圍時往內收；放不下時整列已經塞滿，從右端排起。
        // 中心不計摸牌位；摸牌位一律預留，摸牌與打牌時立牌與副露都不移動。
        val unblockedHandShift = MahjongTileTableLayout.fitHandShift(size, standingTileCount, RESERVE_DRAWN_SLOT, handSpan.left, handSpan.right)
        val standingCentre = MahjongTileTableLayout.handRowEdges(size, standingTileCount, false).let { (it.left + it.right) / 2.0 } - unblockedHandShift
        // 每張牌之後都算了一段間距，最後一張之後的不屬於牌列本身。
        val rowWidth = totalWidth(frontCount, gap) - if (frontCount > 0) size.padding else 0.0
        // 剛好塞滿時兩個界線可能因浮點誤差交錯，以右界為準。
        val frontRight = if (overflows) frontSpan.right else minOf(frontSpan.right, maxOf(frontSpan.left + rowWidth, standingCentre + rowWidth / 2.0))
        val front = rightAlignedRow(items.take(frontCount), size, frontRight, rowZ, y = 0.0, gap = gap)
        if (!overflows) return PlacedItems(handShift = unblockedHandShift, tilesByItem = front)

        val rest = items.drop(frontCount)
        val restWidth = rest.indices.sumOf { index -> rest[index].width + if (index > 0) gapBetween(rest[index - 1], rest[index], groupGap) else 0.0 }
        val secondZ = rowZ - halfDepth - MahjongTileTableLayout.frontMeldGap(size) - halfDepth
        val secondSpan = frontRowSpan(wall, others, river, secondZ, size)
        if (restWidth <= secondSpan.right - secondSpan.left + LAYOUT_EPSILON) {
            val handShift = unblockedHandShift
            if (handFits(size, standingTileCount, handShift, handSpan)) {
                return PlacedItems(handShift = handShift, tilesByItem = front + rightAlignedRow(rest, size, secondSpan.right, secondZ, y = 0.0, gap = groupGap))
            }
        }
        val edgeZ = MahjongTileTableLayout.edgeRowZ(size)
        val edgeSpan = MahjongTileTableLayout.rowSpan(wall, edgeZ - halfDepth, edgeZ + halfDepth, others, size)
        val edge = rightAlignedRow(rest, size, edgeSpan.right, edgeZ, y = 0.0, gap = groupGap, sidewaysDepthAdjust = true)
        val edgeLeft = edge.flatten().minOfOrNull { it.x - it.halfAlong() } ?: edgeSpan.right
        val edgeHandShift = MahjongTileTableLayout.fitHandShift(
            size = size,
            handSize = standingTileCount,
            hasDrawnTile = RESERVE_DRAWN_SLOT,
            leftLimit = handSpan.left,
            rightLimit = edgeLeft - MahjongTileTableLayout.handCornerGap(size),
        )
        val edgePlan = PlacedItems(handShift = edgeHandShift, tilesByItem = front + edge)
        if (handFits(size, standingTileCount, edgeHandShift, handSpan)) return edgePlan
        val layers = stackLayers(rest, size, rowWidth) ?: return edgePlan
        val stacked = layers.flatMapIndexed { layerIndex, layer ->
            rightAlignedRow(layer, size, frontRight, rowZ, y = (layerIndex + 1) * stackLayerHeight(size), gap = groupGap)
        }
        return PlacedItems(handShift = unblockedHandShift, tilesByItem = front + stacked)
    }

    /**
     * 散放牌河可能放牌的正方形，以座位局部座標表示。四面牌牆一樣，所以每個座位看出去都是同一個正方形。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param wall 自己座位的牌牆範圍。沒有牌牆時為 null。
     * @return 正方形。牌河不是散放時為 null。
     */
    private fun scatteredRiver(tileLayout: TableTileLayoutProfile, wall: MahjongSeatWallClearance?): SeatWallFootprint? {
        if (tileLayout.discardArea != TableDiscardArea.SCATTERED) return null
        val bounds = MahjongTileTableLayout.scatterBounds(tileLayout, wall?.longestSideStacks)
        return SeatWallFootprint(x = 0.0, z = 0.0, halfWidth = bounds.reach, halfDepth = bounds.reach, cos = bounds.cos, sin = bounds.sin)
    }

    /**
     * 牌牆與手牌之間一條副露列可用的範圍：不碰到牌牆、[others] 與散放的牌河，也不伸進左右兩家的副露列。
     *
     * @param wall 自己座位的牌牆範圍。沒有牌牆時為 null。
     * @param others 其他座位的牌。
     * @param river 散放牌河的正方形，牌河不是散放時為 null。斜擺的正方形只在一個桌角伸進這一列，從那一端讓開。
     * @param rowZ 這一列平放牌中心的局部 Z。
     * @param size 牌的尺寸。
     * @return 可用範圍。
     */
    @Suppress("LongParameterList")
    private fun frontRowSpan(
        wall: MahjongSeatWallClearance?,
        others: MahjongSeatAreaObstacles,
        river: SeatWallFootprint?,
        rowZ: Double,
        size: MahjongTileSize,
    ): RowSpan {
        val halfDepth = size.height / 2.0
        // 左右兩家的副露列與這一列垂直，在桌角交會。牌牆摸走後不再擋住這一列，所以另外限制這一列不伸進左右兩家的副露列。
        val neighbourRowInner = rowZ - halfDepth - MahjongTileTableLayout.handCornerGap(size)
        val span = MahjongTileTableLayout.rowSpan(wall, rowZ - halfDepth, rowZ + halfDepth, others, size).let { span ->
            RowSpan(left = maxOf(span.left, -neighbourRowInner), right = minOf(span.right, neighbourRowInner))
        }
        val (riverLeft, riverRight) = river?.xRangeWithin(rowZ - halfDepth, rowZ + halfDepth, size.padding) ?: return span
        return when {
            riverLeft > 0.0 -> RowSpan(span.left, minOf(span.right, riverLeft))
            riverRight < 0.0 -> RowSpan(maxOf(span.left, riverRight), span.right)
            else -> RowSpan(span.left, span.left)
        }
    }

    /**
     * 從 [right] 往左排一列，項目由右到左依序排。
     *
     * @param items 要排的項目，第一項在最右邊。
     * @param size 牌的尺寸。
     * @param right 這一列的右界。
     * @param z 這一列平放牌中心的局部 Z。
     * @param y 這一列牌底部的高度。
     * @param gap 副露之間的間距。
     * @param sidewaysDepthAdjust 橫放牌的外緣是否與直立牌對齊同一條線，貼齊桌緣的列使用。
     * @return 每項的牌。
     */
    @Suppress("LongParameterList")
    private fun rightAlignedRow(
        items: List<AreaItem>,
        size: MahjongTileSize,
        right: Double,
        z: Double,
        y: Double,
        gap: Double,
        sidewaysDepthAdjust: Boolean = false,
    ): List<List<PlannedTile>> {
        var cursor = right
        return items.mapIndexed { index, item ->
            if (index > 0) cursor -= gapBetween(items[index - 1], item, gap)
            item.slots.reversed().map { slot ->
                val tileZ = if (sidewaysDepthAdjust) z - slot.depthOffset() else z
                val tile = PlannedTile(slot.tileId, cursor - slot.alongWidth / 2.0, tileZ, slot.isSideways, size, y)
                cursor -= slot.alongWidth + size.padding
                tile
            }.reversed()
        }
    }

    /** 兩個相鄰項目之間的間距：相鄰兩張移出的牌之間沒有間距，其餘為 [gap]。 */
    private fun gapBetween(previous: AreaItem, next: AreaItem, gap: Double): Double = if (previous.meldIndex == null && next.meldIndex == null) 0.0 else gap

    /**
     * 桌角副露中的一張牌，貼齊桌緣。
     *
     * @param slot 這張牌的擺法。
     * @param alongOffsetFromCorner 牌中心距離桌角錨點的距離。
     * @param depthOffset 往桌心額外推的距離。
     * @param y 離桌面的高度。
     * @return 局部座標。
     */
    private fun cornerTile(slot: PlannedSlot, alongOffsetFromCorner: Double, depthOffset: Double, y: Double): PlannedTile {
        // 疊在橫放牌旁的加槓牌同樣橫放，前後只佔牌的寬度。
        val halfDepth = if (slot.isSideways || slot.isAddedBeside) slot.size.width / 2.0 else slot.size.height / 2.0
        return PlannedTile(
            tileId = slot.tileId,
            x = MahjongTileTableLayout.MELD_AREA_CORNER_OFFSET - alongOffsetFromCorner,
            z = MahjongTileTableLayout.MELD_NEAR_EDGE_LINE - halfDepth - depthOffset,
            isSideways = slot.isSideways || slot.isAddedBeside,
            size = slot.size,
            y = y,
        )
    }

    /**
     * 一組副露依配置由右到左擺放的每張牌。
     *
     * 被鳴的牌橫放時依來源方向決定位置。加槓補上的牌依配置疊在橫放牌旁或接在同一列最右邊。
     *
     * @param meld 副露。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param playerCount 本局玩家人數。
     * @return 由右到左的擺法。疊放的加槓牌緊接在它所靠的橫放牌之後。
     */
    private fun meldGroup(
        meld: MahjongMeldTileGroup,
        tileLayout: TableTileLayoutProfile,
        playerCount: Int,
    ): List<PlannedSlot> {
        val addedBeside = meld.type == MeldType.AddedKan && tileLayout.addedKan == TableAddedKanPlacement.BESIDE_CLAIMED_TILE
        val addedTileId = if (addedBeside) meld.tileIds.last() else null
        val rowTileIds = if (addedTileId != null) meld.tileIds.dropLast(1) else meld.tileIds
        val sidewaysTileId = meld.calledTileId?.takeIf { tileLayout.claimedTileSideways }
        val sidewaysSlot = sidewaysTileId?.let {
            MahjongTileTableLayout.sidewaysSlotIndex(meldDisplayDirection(meld.sourceDirection, playerCount), rowTileIds.size)
        }
        val remaining = ArrayDeque(rowTileIds.filterNot { it == sidewaysTileId })
        val tileAtSlot = rowTileIds.indices.map { slot -> if (slot == sidewaysSlot) sidewaysTileId else remaining.removeFirst() }
        return buildList {
            for (slot in rowTileIds.indices.reversed()) {
                add(PlannedSlot(tileAtSlot[slot], isSideways = slot == sidewaysSlot, size = tileLayout.tileSize))
                if (slot == sidewaysSlot && addedTileId != null) {
                    add(PlannedSlot(addedTileId, isSideways = false, size = tileLayout.tileSize, isAddedBeside = true))
                }
            }
        }.let { slots -> if (tileLayout.meldArea == TableMeldArea.CORNER) slots else slots.reversed() }
    }

    /** 這張副露牌是否蓋著擺放，依副露的逐牌描述判定，不以副露種類推測。 */
    private fun MahjongMeldTileGroup.isFaceDown(tileId: Uuid): Boolean = allTilesFaceDown || tileId in faceDownTileIds

    /** 計算手牌平移時一律預留摸牌位，摸牌與打牌時手牌不移動。 */
    private const val RESERVE_DRAWN_SLOT: Boolean = true

    /** 判斷手牌是否放得下時容許的浮點誤差。 */
    private const val LAYOUT_EPSILON: Double = 1.0e-9

    /**
     * 往上疊的牌每層的高度：平放牌的厚度加上一點間隙。
     *
     * @param size 牌的尺寸。
     * @return 每層的高度。
     */
    private fun stackLayerHeight(size: MahjongTileSize): Double = size.depth + size.padding
}

/**
 * 一張牌在牌列中的擺法。
 *
 * @property tileId 牌識別碼。移出的牌在排法階段只用張數，為 null。
 * @property isSideways 是否橫放。
 * @property size 牌的尺寸。
 * @property isAddedBeside 是否為疊在橫放牌旁的加槓牌，不佔用橫向格位。
 */
private data class PlannedSlot(
    val tileId: Uuid?,
    val isSideways: Boolean,
    val size: MahjongTileSize,
    val isAddedBeside: Boolean = false,
) {
    /** 沿排列方向佔用的寬度。 */
    val alongWidth: Double get() = if (isSideways) size.height else size.width

    /**
     * 貼齊桌緣時，橫放牌比直立牌少佔的深度，讓兩種朝向的外緣對齊同一條線。
     *
     * @return 往桌緣方向的修正量（負值）。
     */
    fun depthOffset(): Double = if (isSideways) (size.width - size.height) / 2.0 else 0.0
}

/**
 * 從桌角排出的一列。
 *
 * @property tiles 每項的牌。
 * @property width 從桌角算起的寬度。
 */
private class CornerRow(val tiles: List<List<PlannedTile>>, val width: Double)

/**
 * 牌區中一起移動的一項：一組副露，或一張移出的牌。
 *
 * @property slots 這一項的牌，依擺放順序排列。
 * @property meldIndex 副露的宣告順序。移出的牌為 null。
 */
private class AreaItem(val slots: List<PlannedSlot>, val meldIndex: Int?) {
    /** 沿排列方向佔用的寬度，不含疊在橫放牌旁的加槓牌。 */
    val width: Double = slots.filterNot { it.isAddedBeside }.let { row ->
        row.sumOf { it.alongWidth } + (row.size - 1).coerceAtLeast(0) * (row.firstOrNull()?.size?.padding ?: 0.0)
    }
}

/**
 * 桌角的一種排法。
 *
 * @property tilesByItem 每項的牌，依項目順序排列。
 * @property secondRowTiles 排在第二列的牌，要避開牌牆與其他座位的牌。
 * @property width 桌角各列從桌角算起最寬的寬度。
 */
private class CornerArrangement(val tilesByItem: List<List<PlannedTile>>, val secondRowTiles: List<PlannedTile>, val width: Double)

/**
 * 排好的項目與手牌平移。
 *
 * @property handShift 立牌與摸牌位往玩家左手邊平移的距離。
 * @property tilesByItem 每項的牌，依項目順序排列。
 */
private class PlacedItems(val handShift: Double, val tilesByItem: List<List<PlannedTile>>)

/**
 * 一張副露或移出的牌在座位局部座標中的中心與朝向。
 *
 * @property x 局部 X。
 * @property z 局部 Z。
 * @property isSideways 是否橫放。
 */
internal data class AreaTileFootprint(val x: Double, val z: Double, val isSideways: Boolean)

/**
 * 一張牌的局部座標。
 *
 * @property tileId 牌識別碼。移出的牌為 null。
 * @property x 局部 X，往玩家右手邊為正。
 * @property z 局部 Z，往玩家方向為正。
 * @property isSideways 是否橫放。
 * @property size 牌的尺寸。
 * @property y 離桌面的高度。往上疊的牌大於 0。
 */
private data class PlannedTile(
    val tileId: Uuid?,
    val x: Double,
    val z: Double,
    val isSideways: Boolean,
    val size: MahjongTileSize,
    val y: Double = 0.0,
) {
    /** 沿排列方向的一半寬度。 */
    fun halfAlong(): Double = (if (isSideways) size.height else size.width) / 2.0

    /** 垂直排列方向的一半深度。 */
    fun halfAcross(): Double = (if (isSideways) size.width else size.height) / 2.0

    /** 是否碰到 [footprints] 中任一個範圍。 */
    fun overlapsAny(footprints: List<SeatWallFootprint>): Boolean = footprints.any { footprint ->
        footprint.overlapsAxisAligned(centerX = x, centerZ = z, halfX = halfAlong(), halfZ = halfAcross())
    }

    /** 從桌角副露的桌緣界線到這張牌靠桌心那一側邊緣的距離。 */
    fun depthFromEdge(): Double = MahjongTileTableLayout.MELD_NEAR_EDGE_LINE - z + halfAcross()
}

/**
 * 一位玩家牌區的排法。
 *
 * @property handShift 立牌與摸牌位往玩家左手邊平移的距離，負值往右手邊。
 * @property meldTiles 依宣告順序排列的副露，每組的牌依擺放順序排列。
 * @property setAsideTiles 依移出順序排列的移出牌。
 */
private data class AreaPlan(
    val handShift: Double,
    val meldTiles: List<List<PlannedTile>>,
    val setAsideTiles: List<PlannedTile>,
)
