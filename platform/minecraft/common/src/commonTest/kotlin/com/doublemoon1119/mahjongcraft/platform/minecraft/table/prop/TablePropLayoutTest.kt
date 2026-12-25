package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableLayoutConstants
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropKindDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** [TablePropPresentation] 的中央區域與內容驗證。 */
class TablePropLayoutTest {
    /** 中央物件的配置可重現，完整邊界位於共用區域內。 */
    @Test
    fun `center placements are deterministic and inside shared region`() {
        val presentation = presentation(
            TablePropPlacement(
                id = "example:bonus-a",
                kind = "example:tile",
                content = TablePropContent.CustomVariant("1"),
                location = TablePropLocation.Center(order = 0),
            ),
            TablePropPlacement(
                id = "example:bonus-b",
                kind = "example:tile",
                content = TablePropContent.CustomVariant("2"),
                location = TablePropLocation.Center(order = 1),
            ),
        )
        val definitions = mapOf(
            pair = "example:tile" to TablePropKindDefinition(
                id = "example:tile",
                dimensions = TablePropDimensions(width = 0.1, height = 0.1, depth = 0.1),
                acceptsContent = { it == TablePropContent.CustomVariant("1") || it == TablePropContent.CustomVariant("2") },
            ),
        )

        val first = assertIs<TablePropLayoutResult.Success>(presentation.targets(definitions))
        val second = assertIs<TablePropLayoutResult.Success>(presentation.targets(definitions))

        assertEquals(first.targets, second.targets)
        assertTrue(first.targets.all { target -> target.x in 0.0..1.0 && target.z in 0.0..1.0 })
    }

    /** 中央物件每排最多三個，每一排都置中。 */
    @Test
    fun `center props form centered rows of three`() {
        val placements = List(5) { placement("example:center_$it", it) }
        val definitions = placements.associate { placement ->
            placement.kind to TablePropKindDefinition(
                id = placement.kind,
                dimensions = TablePropDimensions(width = 0.1, height = 0.1, depth = 0.1),
                acceptsContent = { true },
            )
        }
        val result = assertIs<TablePropLayoutResult.Success>(presentation(*placements.toTypedArray()).targets(definitions))
        val rows = result.targets.map(::local).groupBy { (it.z * 1000).roundToInt() }.toSortedMap().values

        assertEquals(listOf(3, 2), rows.map { it.size })
        rows.forEach { row -> assertEquals(0.0, row.sumOf { it.x }, 1.0e-6) }
    }

    /** 未通過種類內容驗證時，不產生部分配置。 */
    @Test
    fun `unknown content is rejected before placement`() {
        val presentation = presentation(
            TablePropPlacement(
                id = "example:bonus-a",
                kind = "example:tile",
                content = TablePropContent.CustomVariant("unknown"),
                location = TablePropLocation.Center(order = 0),
            ),
        )
        val result = presentation.targets(
            definitions = mapOf(
                pair = "example:tile" to TablePropKindDefinition(
                    id = "example:tile",
                    dimensions = TablePropDimensions(0.1, 0.1, 0.1),
                    acceptsContent = { it == TablePropContent.CustomVariant("known") },
                ),
            ),
        )

        assertEquals(TablePropLayoutFailure.INVALID_PLACEMENT, assertIs<TablePropLayoutResult.Invalid>(result).reason)
    }

    /** 完整尺寸超出中央區域時拒絕配置。 */
    @Test
    fun `center allocation rejects an object that cannot fit`() {
        val presentation = presentation(
            TablePropPlacement(
                id = "example:oversized",
                kind = "example:oversized",
                content = TablePropContent.CustomVariant("default"),
                location = TablePropLocation.Center(order = 0),
            ),
        )
        val result = presentation.targets(
            definitions = mapOf(
                pair = "example:oversized" to TablePropKindDefinition(
                    id = "example:oversized",
                    dimensions = TablePropDimensions(0.8, 0.1, 0.8),
                ),
            ),
        )

        assertEquals(TablePropLayoutFailure.NO_SPACE, assertIs<TablePropLayoutResult.Invalid>(result).reason)
    }

    /** 不同尺寸可混排，輸入順序不改變配置。 */
    @Test
    fun `center allocation is independent of input order and supports mixed sizes`() {
        val first = presentation(
            placement("example:chip", 2),
            placement("example:tile", 1),
            placement("other:tile", 0),
        )
        val reversed = presentation(
            placement("other:tile", 0),
            placement("example:tile", 1),
            placement("example:chip", 2),
        )
        val definitions = mapOf(
            "example:chip" to TablePropKindDefinition("example:chip", TablePropDimensions(0.04, 0.02, 0.04)),
            "example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.12, 0.15, 0.08)),
            "other:tile" to TablePropKindDefinition("other:tile", TablePropDimensions(0.08, 0.15, 0.08)),
        )

        val firstTargets = assertIs<TablePropLayoutResult.Success>(first.targets(definitions)).targets.sortedBy { it.id }
        val reversedTargets = assertIs<TablePropLayoutResult.Success>(reversed.targets(definitions)).targets.sortedBy { it.id }
        assertEquals(firstTargets, reversedTargets)
    }

    /** 四種桌子朝向皆保留完整中央邊界。 */
    @Test
    fun `center allocation stays inside the region for every table facing`() {
        val definition = mapOf(
            pair = "example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.12, 0.15, 0.08)),
        )
        MahjongTableFacing.entries.forEach { facing ->
            val result = assertIs<TablePropLayoutResult.Success>(
                value = presentation(placement("example:tile", 0), tableFacing = facing).targets(definition),
            )
            val target = result.targets.single()
            val half = TablePropPresentation.centerHalfExtent(TableTileLayoutProfile.STANDARD)
            assertTrue(target.x - 0.12 / 2.0 >= 0.5 - half)
            assertTrue(target.x + 0.12 / 2.0 <= 0.5 + half)
            assertTrue(target.z - 0.08 / 2.0 >= 0.5 - half)
            assertTrue(target.z + 0.08 / 2.0 <= 0.5 + half)
        }
    }

    /** 中央物件避開跨入中央的座位物件。 */
    @Test
    fun `center allocation avoids a seat prop that reaches into the center`() {
        val seat = TablePropPlacement(
            id = "example:seat-blocker",
            kind = "example:blocker",
            content = TablePropContent.CustomVariant("default"),
            location = TablePropLocation.Seat(
                seatIndex = 0,
                anchor = TableSeatAnchor.DISCARD_INNER_EDGE,
                offset = TableSeatOffset(z = -0.5),
            ),
        )
        val center = placement("example:center", 0)
        val definitions = mapOf(
            "example:blocker" to TablePropKindDefinition("example:blocker", TablePropDimensions(0.3, 0.3, 0.3)),
            "example:center" to TablePropKindDefinition("example:center", TablePropDimensions(0.3, 0.3, 0.3)),
        )
        val result = assertIs<TablePropLayoutResult.Success>(presentation(seat, center).targets(definitions))
        assertTrue(result.targets.map { it.id }.containsAll(listOf("example:seat-blocker", "example:center")))
        val centerTarget = result.targets.first { it.id == "example:center" }
        val seatTarget = result.targets.first { it.id == "example:seat-blocker" }
        assertTrue(centerTarget.x != seatTarget.x || centerTarget.z != seatTarget.z)
        assertTrue(
            actual = !TablePropBounds.of(centerTarget, definitions.getValue("example:center").dimensions)
                .overlaps(TablePropBounds.of(seatTarget, definitions.getValue("example:blocker").dimensions)),
        )
    }

    /** 座位物件剛好貼住桌心位置時，中央物件改用下一個候選位置，與它保持最小間距。 */
    @Test
    fun `center allocation keeps a gap from a seat prop touching the table center`() {
        val definitions = mapOf(
            "example:blocker" to TablePropKindDefinition("example:blocker", TablePropDimensions(0.3, 0.3, 0.3)),
            "example:center" to TablePropKindDefinition("example:center", TablePropDimensions(0.3, 0.3, 0.3)),
        )
        val origin = seatBlockerLocalBounds(0.0, definitions)
        val moved = seatBlockerLocalBounds(-0.1, definitions)
        val alongX = moved.minX != origin.minX
        val (start, shifted) = if (alongX) origin.minX to moved.minX else origin.minZ to moved.minZ
        val step = (shifted - start) / -0.1
        // 讓座位物件靠近桌心那一側的邊緣，剛好貼在桌心候選位置（半邊長 0.15）的邊緣上。
        val nearEdge = if (start > 0) start else start + 0.3
        val target = if (start > 0) 0.15 else -0.15
        val offset = (target - nearEdge) / step
        val seat = seatBlocker(offset)
        val touching = seatBlockerLocalBounds(offset, definitions)
        val atCenter = TablePropBounds.of(TablePropTarget("example:center", "example:rule", "example:center", TablePropContent.CustomVariant("default"), 0.0, 0.0, 0.0, 0f), definitions.getValue("example:center").dimensions)
        assertFalse(touching.overlaps(atCenter))
        assertTrue(touching.overlaps(atCenter.expandedHorizontally(TableLayoutConstants.CENTER_PROP_GAP)))

        val result = assertIs<TablePropLayoutResult.Success>(presentation(seat, placement("example:center", 0)).targets(definitions))

        val center = local(result.targets.single { it.id == "example:center" })
        val centerBounds = TablePropBounds.of(center, definitions.getValue("example:center").dimensions)
        assertTrue(center.x != 0.0 || center.z != 0.0)
        assertFalse(touching.overlaps(centerBounds.expandedHorizontally(TableLayoutConstants.CENTER_PROP_GAP)))
    }

    /** 垂直分層的物件可上下相接而不重疊。 */
    @Test
    fun `vertically separated seat props do not overlap`() {
        val definitions = mapOf(
            pair = "example:stick" to TablePropKindDefinition("example:stick", TablePropDimensions(0.1, 0.05, 0.1)),
        )
        val result = presentation(
            TablePropPlacement("example:stick-low", "example:stick", TablePropContent.CustomVariant("a"), TablePropLocation.Seat(0, TableSeatAnchor.MELD_CORNER, TableSeatOffset(y = 0.0))),
            TablePropPlacement("example:stick-high", "example:stick", TablePropContent.CustomVariant("b"), TablePropLocation.Seat(0, TableSeatAnchor.MELD_CORNER, TableSeatOffset(y = 0.1))),
        ).targets(definitions)
        assertIs<TablePropLayoutResult.Success>(result)
    }

    /** 非有限轉角不得進入幾何計算。 */
    @Test
    fun `non finite center rotation is rejected`() {
        val result = presentation(
            TablePropPlacement(
                id = "example:nan",
                kind = "example:tile",
                content = TablePropContent.CustomVariant("default"),
                location = TablePropLocation.Center(order = 0, yaw = Float.NaN),
            ),
        ).targets(mapOf("example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.1, 0.1, 0.1))))

        assertEquals(TablePropLayoutFailure.INVALID_PLACEMENT, assertIs<TablePropLayoutResult.Invalid>(result).reason)
    }

    /** 同樣的物件不因規則身分得到不同的中央保留區。 */
    @Test
    fun `rules receive identical space without a riichi reservation`() {
        val scene = presentation(placement("example:tile", 0))
        val definitions = mapOf("example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.7, 0.05, 0.7)))
        val custom = assertIs<TablePropLayoutResult.Success>(scene.targets(definitions)).targets.single()
        val riichi = assertIs<TablePropLayoutResult.Success>(scene.copy(ruleModuleId = "mahjongcraft:riichi").targets(definitions)).targets.single()
        assertEquals(custom.copy(ruleModuleId = riichi.ruleModuleId), riichi)
    }

    /** 中央保留依旋轉後的完整範圍判斷，不會只檢查中心點或忽略朝向。 */
    @Test
    fun `center reservation uses rotated bounds rather than the anchor point`() {
        val scene = presentation()
        val target = TablePropTarget(
            id = "example:edge",
            ruleModuleId = "example:rule",
            kind = "example:stick",
            content = TablePropContent.CustomVariant("default"),
            x = 1.02,
            y = 65.0,
            z = 0.5,
            yaw = 0f,
        )
        val dimensions = TablePropDimensions(0.4, 0.01, 0.02)
        assertTrue(intersectsTablePropCenter(scene.tableLocation, target, dimensions, TableTileLayoutProfile.STANDARD))
        assertFalse(intersectsTablePropCenter(scene.tableLocation, target.copy(yaw = 90f), dimensions, TableTileLayoutProfile.STANDARD))
    }

    /** 第三方設定的任意有限轉角會隨桌子旋轉，並以旋轉後的完整尺寸檢查可用空間。 */
    @Test
    fun `custom center yaw follows table facing and affects occupied space`() {
        val placement = placement("example:tile", 0)
        val scene = presentation(
            placement.copy(location = TablePropLocation.Center(order = 0, yaw = 45f)),
            tableFacing = MahjongTableFacing.EAST,
        )
        val dimensions = mapOf("example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.6, 0.05, 0.2)))
        val target = assertIs<TablePropLayoutResult.Success>(scene.targets(dimensions)).targets.single()
        assertEquals(135f, target.yaw)

        val wide = mapOf("example:tile" to TablePropKindDefinition("example:tile", TablePropDimensions(0.78, 0.05, 0.78)))
        assertIs<TablePropLayoutResult.Success>(presentation(placement).targets(wide))
        assertEquals(TablePropLayoutFailure.NO_SPACE, assertIs<TablePropLayoutResult.Invalid>(scene.targets(wide)).reason)
    }

    /**
     * 建立中央物件的固定測試描述。
     *
     * @param id 種類與物件的完整識別碼。
     * @param order 中央配置順序。
     * @return 使用預設內容的中央物件。
     */
    private fun placement(id: String, order: Int) = TablePropPlacement(
        id = id,
        kind = id,
        content = TablePropContent.CustomVariant("default"),
        location = TablePropLocation.Center(order),
    )

    /**
     * 建立第一個座位牌河內緣、沿座位方向位移的阻擋物件。
     *
     * @param offsetZ 沿座位方向的位移。
     * @return 座位物件。
     */
    private fun seatBlocker(offsetZ: Double) = TablePropPlacement(
        id = "example:seat-blocker",
        kind = "example:blocker",
        content = TablePropContent.CustomVariant("default"),
        location = TablePropLocation.Seat(seatIndex = 0, anchor = TableSeatAnchor.DISCARD_INNER_EDGE, offset = TableSeatOffset(z = offsetZ)),
    )

    /**
     * 取得阻擋物件以桌心為原點的占用範圍。
     *
     * @param offsetZ 沿座位方向的位移。
     * @param definitions 物件種類定義。
     * @return 桌心座標下的占用盒。
     */
    private fun seatBlockerLocalBounds(
        offsetZ: Double,
        definitions: Map<String, TablePropKindDefinition>,
    ): TablePropBounds {
        val result = assertIs<TablePropLayoutResult.Success>(presentation(seatBlocker(offsetZ)).targets(definitions))
        return TablePropBounds.of(local(result.targets.single()), definitions.getValue("example:blocker").dimensions)
    }

    /**
     * 把南向測試桌上的世界落點轉回以桌心為原點的座標。
     *
     * @param target 世界中的落點。
     * @return 桌心座標下的落點。
     */
    private fun local(target: TablePropTarget): TablePropTarget = target.copy(x = -(target.x - 0.5), y = target.y - 65.0, z = -(target.z - 0.5), yaw = target.yaw - 180f)

    /**
     * 建立固定座標與四人座位的測試場景。
     *
     * @param placements 場景中的全部物件。
     * @param tableFacing 測試用桌子朝向。
     * @return 尚未執行幾何配置的場景。
     */
    private fun presentation(
        vararg placements: TablePropPlacement,
        tableFacing: MahjongTableFacing = MahjongTableFacing.SOUTH,
    ) = TablePropPresentation(
        ruleModuleId = "example:rule",
        tableId = Uuid.random(),
        matchId = Uuid.random(),
        tableLocation = TableLocation(dimensionId = "minecraft:overworld", x = 0, y = 64, z = 0),
        tableFacing = tableFacing,
        seatLayout = MahjongTableSeatLayout.FOUR_PLAYER,
        tileLayout = TableTileLayoutProfile.STANDARD,
        placements = placements.toList(),
    )
}
