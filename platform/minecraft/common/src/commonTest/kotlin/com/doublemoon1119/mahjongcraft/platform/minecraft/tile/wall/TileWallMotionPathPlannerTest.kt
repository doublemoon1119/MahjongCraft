package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacementOffset
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallSideLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileWallSideStacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.TileWallMotionSegment
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.sampled
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
/** 驗證牌牆路徑分類、圓角、時長與桌面朝向等價性。 */
class TileWallMotionPathPlannerTest {
    /** 同一牆面上的水平移動只需要一段。 */
    @Test
    fun `same side movement uses one segment`() {
        val result = completedPath(position(0, 4, 0), position(0, 5, 0))

        assertEquals(1, result.segments.size)
        assertTrue(result.segments.single().durationTicks > 0)
    }

    /** 各面墩數不同時，短的一面最後一墩到下一面第一墩只轉一個牆角。 */
    @Test
    fun `uneven walls turn one corner after the last stack of a short side`() {
        val context = CONTEXT.copy(sideStacks = TileWallSideStacks(listOf(14, 13, 14, 13)))

        val decision = TileWallMotionPathPlanner.plan(context = context, start = position(1, 12, 0), end = position(2, 0, 0))

        assertEquals(1, assertIs<TileWallMotionPathDecision.Completed>(decision).segments.single().corners.size)
        val sameSide = TileWallMotionPathPlanner.plan(context = context, start = position(1, 11, 0), end = position(1, 12, 0))
        assertEquals(0, assertIs<TileWallMotionPathDecision.Completed>(sameSide).segments.single().corners.size)
    }

    /** 原地上下換層只建立垂直線段。 */
    @Test
    fun `layer movement uses one vertical segment`() {
        val result = completedPath(position(0, 4, 1), position(0, 4, 0))
        val segment = result.segments.single()

        assertEquals(segment.start.x, segment.end.x, TOLERANCE)
        assertEquals(segment.start.z, segment.end.z, TOLERANCE)
        assertTrue(segment.start.y > segment.end.y)
    }

    /** 相鄰牆面繞過外側的圓角，不以直線切過內側。 */
    @Test
    fun `adjacent sides use rounded outer path`() {
        val result = completedPath(position(0, 16, 0), position(1, 0, 0))

        val segment = result.segments.single()
        assertEquals(1, segment.corners.size)
        val centerX = CONTEXT.controllerX + 0.5
        val centerZ = CONTEXT.controllerZ + 0.5
        val directMidX = (segment.start.x + segment.end.x) / 2.0
        val directMidZ = (segment.start.z + segment.end.z) / 2.0
        val pathMiddle = segment.sampled().let { it[it.size / 2] }
        assertTrue(
            actual = hypot(pathMiddle.x - centerX, pathMiddle.z - centerZ) >
                hypot(directMidX - centerX, directMidZ - centerZ),
        )
    }

    /** 同一個 base position 的小數位移進入牆角時，也必須辨識為圓角路徑。 */
    @Test
    fun `fractional offset in last stack uses rounded corner path`() {
        val start = position(0, 16, 0)
        val end = start.copy(offset = TileWallPlacementOffset(alongWallStacks = 0.25))
        val result = completedPath(start, end)

        assertEquals(1, result.segments.single().corners.size)
    }

    /** 三面牌牆隔著空座位的兩面之間移動時，兩個桌角都走外圓角，不經過銳利的桌角。 */
    @Test
    fun `moving across the empty seat rounds both outer corners`() {
        val points = acrossEmptySeat().segments.single().sampled()
        val centerX = THREE_SIDE_CONTEXT.controllerX + 0.5
        val centerZ = THREE_SIDE_CONTEXT.controllerZ + 0.5
        val reach = points.maxOf { maxOf(abs(it.x - centerX), abs(it.z - centerZ)) }

        assertTrue(points.none { abs(abs(it.x - centerX) - reach) < 1e-6 && abs(abs(it.z - centerZ) - reach) < 1e-6 }, "passes a sharp corner")
        assertTrue(points.count { abs(abs(it.x - centerX) - reach) > 1e-6 && abs(abs(it.z - centerZ) - reach) > 1e-6 } >= 2, "no rounded corner")
    }

    /** 沿空座位那一側的直線段不轉向，轉向只在桌角的圓角內完成。 */
    @Test
    fun `moving across the empty seat turns only at the corners`() {
        val points = acrossEmptySeat().segments.single().sampled()
        val centerX = THREE_SIDE_CONTEXT.controllerX + 0.5
        val reach = points.maxOf { abs(it.x - centerX) }
        val straight = points.filter { abs(abs(it.x - centerX) - reach) < 1e-6 }

        assertTrue(straight.size > 1, "no straight leg beside the empty seat")
        straight.forEach { assertEquals((points.first().yaw + 270.0f).mod(360.0f), it.yaw.mod(360.0f), 0.01f, "the straight leg faces halfway through the turn") }
    }

    /** 跨越不相鄰牆面必須拒絕，不得退化成穿過桌面的直線。 */
    @Test
    fun `non adjacent sides are rejected`() {
        val decision = TileWallMotionPathPlanner.plan(CONTEXT, position(0, 8, 0), position(2, 8, 0))

        assertEquals(
            expected = TileWallMotionPathDecision.Rejected(TileWallMotionPathRejection.NON_ADJACENT_SIDES),
            actual = decision,
        )
    }

    /** 同時水平移動與換層時必須由 presenter 拆開，不由 planner 猜測先後。 */
    @Test
    fun `mixed horizontal and vertical movement is rejected`() {
        val decision = TileWallMotionPathPlanner.plan(CONTEXT, position(0, 4, 0), position(0, 5, 1))

        assertEquals(
            expected = TileWallMotionPathDecision.Rejected(TileWallMotionPathRejection.MIXED_HORIZONTAL_AND_VERTICAL),
            actual = decision,
        )
    }

    /** 桌子旋轉後路徑段數、時長與各段長度保持一致。 */
    @Test
    fun `table facing rotation preserves path geometry`() {
        val north = completedPath(position(0, 16, 0), position(1, 0, 0), MahjongTableFacing.NORTH)
        val east = completedPath(position(0, 16, 0), position(1, 0, 0), MahjongTableFacing.EAST)

        assertEquals(north.segments.map { it.durationTicks }, east.segments.map { it.durationTicks })
        north.segments.zip(east.segments).forEach { (northSegment, eastSegment) ->
            assertEquals(length(northSegment), length(eastSegment), TOLERANCE)
        }
    }

    /** 最短 yaw 角差不會繞遠路。 */
    @Test
    fun `shortest yaw delta crosses zero correctly`() {
        assertEquals(20.0f, shortestYawDeltaDegrees(350.0f, 10.0f))
        assertEquals(-20.0f, shortestYawDeltaDegrees(10.0f, 350.0f))
    }

    /**
     * 取得指定起訖 placement 的成功路徑。
     *
     * @param start 起點 placement。
     * @param end 終點 placement。
     * @param facing 桌面朝向。預設朝北。
     * @return planner 成功產生的路徑。
     */
    private fun completedPath(
        start: TileWallPlacement,
        end: TileWallPlacement,
        facing: MahjongTableFacing = MahjongTableFacing.NORTH,
    ): TileWallMotionPathDecision.Completed = assertIs(
        value = TileWallMotionPathPlanner.plan(CONTEXT.copy(tableFacing = facing), start, end),
    )

    /**
     * 三面牌牆時，從莊家面前的牌牆隔著空座位移到另一面的路徑。
     *
     * @return planner 成功產生的路徑。
     */
    private fun acrossEmptySeat(): TileWallMotionPathDecision.Completed = assertIs(
        value = TileWallMotionPathPlanner.plan(THREE_SIDE_CONTEXT, position(0, 16, 0), position(1, 4, 0)),
    )

    /**
     * 建立測試用零 offset placement。
     *
     * @param side 牌牆側面索引。
     * @param stack 側面上的墩索引。
     * @param layer 墩的層索引。
     * @return 對應的零 offset placement。
     */
    private fun position(side: Int, stack: Int, layer: Int): TileWallPlacement = TileWallPlacement(TileWallPosition(side, stack, layer))

    /**
     * 計算單一路徑段的三維長度。
     *
     * @param segment 要計算的路徑段。
     * @return 起點至終點的三維距離。
     */
    private fun length(segment: TileWallMotionSegment): Double {
        val dx = segment.end.x - segment.start.x
        val dy = segment.end.y - segment.start.y
        val dz = segment.end.z - segment.start.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /** 測試共用桌面投影。 */
    private companion object {
        /** 測試共用的桌面投影情境。 */
        val CONTEXT = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 64,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = MahjongTileWallSideLayout.resolve(
                arrangement = TileWallSideArrangement(TileWallSideReference.TABLE, listOf(0, 1, 2, 3)),
                dealerSide = MahjongTableSide.SOUTH,
            ),
            tileLayout = TableTileLayoutProfile.STANDARD,
            sideStacks = TileWallSideStacks.uniform(sideCount = 4, stacksPerSide = 17),
        )

        /** 三面牌牆的桌面投影：第零面在南、第一面在北、第二面在東，西側是沒有牌牆的空座位。 */
        val THREE_SIDE_CONTEXT = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 64,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = MahjongTileWallSideLayout.resolve(
                arrangement = TileWallSideArrangement(TileWallSideReference.TABLE, listOf(0, 2, 1)),
                dealerSide = MahjongTableSide.SOUTH,
            ),
            tileLayout = TableTileLayoutProfile.STANDARD,
            sideStacks = TileWallSideStacks.uniform(sideCount = 3, stacksPerSide = 18),
        )

        /** 三維長度比較使用的誤差容許值。 */
        const val TOLERANCE = 1e-9
    }
}
