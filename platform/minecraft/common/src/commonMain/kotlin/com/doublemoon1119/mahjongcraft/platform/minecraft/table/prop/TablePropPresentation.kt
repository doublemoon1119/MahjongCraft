package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftResourceIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableLayoutConstants
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropKindDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.CenterRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.math.abs
import kotlin.uuid.Uuid
/**
 * 一張桌子此刻應有的全部規則桌面物件，座位與中央物件共用占用檢查。
 *
 * @property tableId 所屬麻將桌的穩定 UUID。
 * @property matchId 這份呈現所屬的場次。建立的 entity 記下它，只尋找、更新與清除這一場的 entity。
 * @property ruleModuleId 產生描述的規則模組，用來選擇公開外觀。
 * @property tableLocation 麻將桌的基準方塊位置。
 * @property tableFacing 桌子的水平朝向。
 * @property seatLayout 完整玩家席位對應的標準布局。
 * @property tileLayout 該規則的桌面牌位配置，決定座位錨點的位置與桌上牌的大小。
 * @property placements 規則描述的完整清單。空清單會清除所有規則物件。
 * @property tilePlacements 已擺在桌上的牌，包括牌牆、手牌、副露、牌河與桌子中央的牌。座位物件碰到任何一張牌就不擺，
 * 中央物件避開擺在中央區域的牌。
 */
data class TablePropPresentation(
    val tableId: Uuid,
    val matchId: Uuid,
    val ruleModuleId: String,
    val tableLocation: TableLocation,
    val tableFacing: MahjongTableFacing,
    val seatLayout: MahjongTableSeatLayout,
    val tileLayout: TableTileLayoutProfile,
    val placements: List<TablePropPlacement>,
    val tilePlacements: List<MahjongTileWallPlacement> = emptyList(),
) {
    /**
     * 牌先擺好，再驗證座位物件，最後按穩定順序擺放中央物件。
     *
     * - 中央物件以桌心為中點分排，見 [centerRowTargets]。排不下或會碰到已擺好的東西時，改為逐一放到第一個可用位置。
     * - 座位物件碰到牌或超出桌面時不擺，列在結果的 [TablePropLayoutResult.Success.dropped]。
     * - 座位物件彼此重疊表示規則的描述有誤，整份配置失敗。
     * - 旋轉尺寸使用保守包圍盒。配置順序不受輸入清單順序影響，也不保證能找到最佳裝箱方式。
     * - 工作量超出保護上限時明確失敗，不嘗試無上限搜尋。
     *
     * @param definitions 登記時固定的種類定義。
     * @return 完整配置。任一內容、位置或占用無效時為失敗，不回傳部分結果。
     */
    fun targets(definitions: Map<String, TablePropKindDefinition>): TablePropLayoutResult {
        if (!MinecraftResourceIds.isValid(ruleModuleId)) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Invalid table prop rule: $ruleModuleId")
        if (placements.size > MAX_PLACEMENTS) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.LIMIT_EXCEEDED, "Too many table props")
        if (placements.map { it.id }.toSet().size != placements.size) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Duplicate table prop ID")
        placements.forEach { placement ->
            if (!MinecraftResourceIds.isValid(placement.id) || !MinecraftResourceIds.isValid(placement.kind)) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Invalid table prop ID: ${placement.id}")
            val definition = definitions[placement.kind] ?: return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Unknown table prop kind: ${placement.kind}")
            if (definition.id != placement.kind || !definition.accepts(placement.content)) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Unsupported table prop content: ${placement.id}")
        }
        val centerHalfExtent = centerHalfExtent(tileLayout)
        val placed = mutableListOf<TablePropTarget>()
        val dropped = mutableListOf<String>()
        val occupied = mutableListOf<TablePropBounds>()
        val tileBounds = tilePlacements.map(::localTileBounds)
        for (placement in placements.filter { it.location is TablePropLocation.Seat }.sortedBy { it.id }) {
            val location = placement.location as TablePropLocation.Seat
            if (location.seatIndex !in 0 until seatLayout.playerCount ||
                !location.yawOffset.isFinite() ||
                !location.offset.x.isFinite() ||
                !location.offset.y.isFinite() ||
                !location.offset.z.isFinite()
            ) {
                return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Invalid seat placement: ${placement.id}")
            }
            val world = MahjongTileTableLayout.seatAnchorPlacement(
                controllerX = tableLocation.x,
                controllerY = tableLocation.y,
                controllerZ = tableLocation.z,
                tableFacing = tableFacing,
                seatLayout = seatLayout,
                tileLayout = tileLayout,
                seatIndex = location.seatIndex,
                anchor = location.anchor,
                offset = location.offset,
                yawOffset = location.yawOffset,
            )
            val target = TablePropTarget(placement.id, ruleModuleId, placement.kind, placement.content, world.x, world.y, world.z, world.yaw)
            val bounds = TablePropBounds.of(toLocal(target), definitions.getValue(placement.kind).dimensionsAt(tileLayout.tileScale))
            if (!bounds.isOnTable() || tileBounds.any { it.overlaps(bounds) }) {
                dropped += placement.id
                continue
            }
            if (occupied.any { it.overlaps(bounds) }) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Overlapping seat props: ${placement.id}")
            placed += target
            occupied += bounds
        }
        tileBounds.filterTo(occupied) { it.reachesCenter(centerHalfExtent) }
        val centers = placements.filter { it.location is TablePropLocation.Center }
            .sortedWith(compareBy<TablePropPlacement> { (it.location as TablePropLocation.Center).order }.thenBy { it.id })
        centers.firstOrNull { !(it.location as TablePropLocation.Center).yaw.isFinite() }?.let { placement ->
            return TablePropLayoutResult.Invalid(TablePropLayoutFailure.INVALID_PLACEMENT, "Invalid center angle: ${placement.id}")
        }
        centerRowTargets(centers, definitions, centerHalfExtent, occupied)?.let { rows ->
            return TablePropLayoutResult.Success(placed + rows.map(::toWorld), dropped)
        }
        for (placement in centers) {
            val location = placement.location as TablePropLocation.Center
            val dimensions = definitions.getValue(placement.kind).dimensionsAt(tileLayout.tileScale)
            val origin = TablePropTarget(placement.id, ruleModuleId, placement.kind, placement.content, 0.0, 0.0, 0.0, location.yaw)
            val size = TablePropBounds.of(origin, dimensions)
            val halfX = size.maxX
            val halfZ = size.maxZ
            if (halfX > centerHalfExtent || halfZ > centerHalfExtent) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.NO_SPACE, "No center space for ${placement.id}")
            val xs = candidates(halfX, centerHalfExtent, occupied.flatMap { listOf(it.minX - TableLayoutConstants.CENTER_PROP_GAP - halfX, it.maxX + TableLayoutConstants.CENTER_PROP_GAP + halfX) })
            val zs = candidates(halfZ, centerHalfExtent, occupied.flatMap { listOf(it.minZ - TableLayoutConstants.CENTER_PROP_GAP - halfZ, it.maxZ + TableLayoutConstants.CENTER_PROP_GAP + halfZ) })
            var attempts = 0
            var selected: TablePropTarget? = null
            search@ for (z in zs) {
                for (x in xs) {
                    if (++attempts > MAX_CENTER_CANDIDATES) return TablePropLayoutResult.Invalid(TablePropLayoutFailure.LIMIT_EXCEEDED, "Too many center candidates for ${placement.id}")
                    val candidate = origin.copy(x = x, z = z)
                    // 中央物件與所有已占用範圍都保持最小間距，不只避免重疊。
                    val spaced = TablePropBounds.of(candidate, dimensions).expandedHorizontally(TableLayoutConstants.CENTER_PROP_GAP)
                    if (occupied.none { it.overlaps(spaced) }) {
                        selected = candidate
                        break@search
                    }
                }
            }
            val target = selected ?: return TablePropLayoutResult.Invalid(TablePropLayoutFailure.NO_SPACE, "No center space for ${placement.id}")
            occupied += TablePropBounds.of(target, dimensions)
            placed += toWorld(target)
        }
        return TablePropLayoutResult.Success(placed, dropped)
    }

    /**
     * 將中央物件分排置中：每排最多三個，方向與第一個物件的朝向一致，朝向不是直角時依桌子的方向。
     *
     * @param centers 依順序排列的中央物件。
     * @param definitions 登記時固定的種類定義。
     * @param halfExtent 中央區域的半邊長。
     * @param occupied 已擺好的占用範圍。
     * @return 以桌心為原點的全部落點。沒有中央物件、超出中央區域或碰到已擺好的東西時為 null。
     */
    private fun centerRowTargets(
        centers: List<TablePropPlacement>,
        definitions: Map<String, TablePropKindDefinition>,
        halfExtent: Double,
        occupied: List<TablePropBounds>,
    ): List<TablePropTarget>? {
        if (centers.isEmpty()) return null
        val firstYaw = (centers.first().location as TablePropLocation.Center).yaw.mod(360f)
        val side = MahjongTableSide.entries.firstOrNull { it.yaw == firstYaw } ?: MahjongTableSide.SOUTH
        val gap = TableLayoutConstants.CENTER_PROP_GAP
        // 先在面向 side 那一家的座標中排好，再轉回桌子的座標。
        val sizes = centers.map { placement ->
            val yaw = (placement.location as TablePropLocation.Center).yaw - side.yaw
            TablePropBounds.of(x = 0.0, y = 0.0, z = 0.0, yaw = yaw, dimensions = definitions.getValue(placement.kind).dimensionsAt(tileLayout.tileScale))
        }
        val rows = CenterRows.of(centers.size)
        val rowDepths = rows.map { row -> row.maxOf { sizes[it].maxZ - sizes[it].minZ } }
        var rowStart = -(rowDepths.sum() + gap * (rows.size - 1)) / 2
        val targets = rows.flatMapIndexed { rowIndex, row ->
            val z = rowStart + rowDepths[rowIndex] / 2
            rowStart += rowDepths[rowIndex] + gap
            var start = -(row.sumOf { sizes[it].maxX - sizes[it].minX } + gap * (row.count() - 1)) / 2
            row.map { index ->
                val width = sizes[index].maxX - sizes[index].minX
                val x = start + width / 2
                start += width + gap
                val placement = centers[index]
                val (tableX, tableZ) = when (side) {
                    MahjongTableSide.SOUTH -> x to z
                    MahjongTableSide.EAST -> z to -x
                    MahjongTableSide.NORTH -> -x to -z
                    MahjongTableSide.WEST -> -z to x
                }
                TablePropTarget(placement.id, ruleModuleId, placement.kind, placement.content, tableX, 0.0, tableZ, (placement.location as TablePropLocation.Center).yaw)
            }
        }
        return targets.takeIf {
            targets.zip(centers).all { (target, placement) ->
                val bounds = TablePropBounds.of(target, definitions.getValue(placement.kind).dimensionsAt(tileLayout.tileScale))
                val inside = maxOf(bounds.maxX, -bounds.minX, bounds.maxZ, -bounds.minZ) <= halfExtent
                val spaced = bounds.expandedHorizontally(gap)
                inside && occupied.none { it.overlaps(spaced) }
            }
        }
    }

    /** 水平範圍是否都在桌面內框之內。 */
    private fun TablePropBounds.isOnTable(): Boolean = minX >= -TABLE_HALF_EXTENT && maxX <= TABLE_HALF_EXTENT && minZ >= -TABLE_HALF_EXTENT && maxZ <= TABLE_HALF_EXTENT

    /** 水平範圍是否伸進半邊長 [halfExtent] 的中央區域，中央物件只需要避開這些牌。 */
    private fun TablePropBounds.reachesCenter(halfExtent: Double): Boolean = minX < halfExtent && maxX > -halfExtent && minZ < halfExtent && maxZ > -halfExtent

    /**
     * 產生中央、邊緣及已占用邊界旁的有限候選位置。
     *
     * @param halfSize 物件在此方向的半尺寸。
     * @param halfExtent 中央區域的半邊長。
     * @param edges 既有物件邊緣旁的候選位置。
     * @return 中央優先、同距離時座標小者優先的合法位置。
     */
    private fun candidates(halfSize: Double, halfExtent: Double, edges: List<Double>): List<Double> = (listOf(0.0, -halfExtent + halfSize, halfExtent - halfSize) + edges)
        .filter { it >= -halfExtent + halfSize && it <= halfExtent - halfSize }
        .distinct().sortedWith(compareBy<Double> { abs(it) }.thenBy { it })

    /**
     * 平放在桌上的一張牌在局部座標中的占用範圍。
     *
     * @param tile 牌的世界位置與朝向。
     * @return 以桌心為原點的占用盒。
     */
    private fun localTileBounds(tile: MahjongTileWallPlacement): TablePropBounds {
        val (x, z) = rotate(tile.x - tableLocation.x - 0.5, tile.z - tableLocation.z - 0.5, inverse = true)
        return TablePropBounds.of(
            x = x,
            y = tile.y - tableLocation.y - 1.0,
            z = z,
            yaw = tile.yaw - facingYaw(),
            dimensions = TablePropDimensions(width = tileLayout.tileSize.width, height = tileLayout.tileSize.depth, depth = tileLayout.tileSize.height),
        )
    }

    /**
     * 將世界位置轉回以桌心為原點的局部座標。
     *
     * @param target 世界中的物件目標。
     * @return 尚未受桌子朝向旋轉的目標。
     */
    private fun toLocal(target: TablePropTarget): TablePropTarget {
        val x = target.x - tableLocation.x - 0.5
        val z = target.z - tableLocation.z - 0.5
        val (localX, localZ) = rotate(x, z, inverse = true)
        return target.copy(x = localX, y = target.y - tableLocation.y - 1.0, z = localZ, yaw = target.yaw - facingYaw())
    }

    /**
     * 將局部落點旋轉並平移到世界座標。
     *
     * @param target 以桌心為原點的物件目標。
     * @return 世界中的物件目標。
     */
    private fun toWorld(target: TablePropTarget): TablePropTarget {
        val (x, z) = rotate(target.x, target.z, inverse = false)
        return target.copy(x = tableLocation.x + 0.5 + x, y = tableLocation.y + 1.0 + target.y, z = tableLocation.z + 0.5 + z, yaw = (target.yaw + facingYaw()).mod(360f))
    }

    /**
     * 依桌子朝向進行直角旋轉。
     *
     * @param x 旋轉前的 X 座標。
     * @param z 旋轉前的 Z 座標。
     * @param inverse 是否反向轉回局部座標。
     * @return 旋轉後的水平座標。
     */
    private fun rotate(x: Double, z: Double, inverse: Boolean): Pair<Double, Double> = when (tableFacing) {
        MahjongTableFacing.NORTH -> x to z
        MahjongTableFacing.EAST -> if (inverse) z to -x else -z to x
        MahjongTableFacing.SOUTH -> -x to -z
        MahjongTableFacing.WEST -> if (inverse) -z to x else z to -x
    }

    /** 取得桌子朝向相對於標準北向的轉角。 */
    private fun facingYaw(): Float = when (tableFacing) {
        MahjongTableFacing.NORTH -> 0f
        MahjongTableFacing.EAST -> 90f
        MahjongTableFacing.SOUTH -> 180f
        MahjongTableFacing.WEST -> 270f
    }

    companion object {
        /**
         * 從四面牌河第一排內緣推導的中央區域半邊長。
         *
         * @param tileLayout 該規則的桌面牌位配置。
         * @return 半邊長。
         */
        fun centerHalfExtent(tileLayout: TableTileLayoutProfile): Double = MahjongTileTableLayout.discardRowBaseOffset(tileLayout) - tileLayout.tileSize.height / 2.0

        /** 桌面可用內框的半寬。座位物件超出這個範圍就不擺。 */
        private const val TABLE_HALF_EXTENT = MahjongTileTableLayout.TABLE_HALF_EXTENT

        /** 單次呈現處理的物件數保護上限，不代表可放置容量。 */
        private const val MAX_PLACEMENTS = 256

        /** 每一物件可嘗試的配置候選數保護上限。 */
        private const val MAX_CENTER_CANDIDATES = 4096
    }
}
