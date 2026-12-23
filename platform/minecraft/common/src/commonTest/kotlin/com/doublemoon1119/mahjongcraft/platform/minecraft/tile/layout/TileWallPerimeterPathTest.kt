package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.TileWallMotionPathDecision
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.TileWallMotionPathPlanner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
/** 驗證相對牌牆的桌面外緣繞行路徑。 */
class TileWallPerimeterPathTest {
    /** 南北兩端會經過桌面東側或西側的兩個外側角點。 */
    @Test
    fun `north south endpoints use an outer perimeter path`() {
        val start = placement(x = 0.5, z = -2.0, yaw = 0f)
        val end = placement(x = 0.5, z = 2.0, yaw = 180f)

        val path = TileWallPerimeterPath.oppositeSidePath(start, end, 0.5, 0.5)

        assertEquals(start, path.first())
        assertEquals(end, path.last())
        assertEquals(4, path.size)
        assertTrue(path.drop(1).dropLast(1).all { it.x == 3.0 || it.x == -2.0 })
    }

    /** 東西兩端會經過桌面北側或南側的兩個外側角點。 */
    @Test
    fun `east west endpoints use an outer perimeter path`() {
        val start = placement(x = -2.0, z = 0.5, yaw = 90f)
        val end = placement(x = 2.0, z = 0.5, yaw = 270f)

        val path = TileWallPerimeterPath.oppositeSidePath(start, end, 0.5, 0.5)

        assertEquals(start, path.first())
        assertEquals(end, path.last())
        assertEquals(4, path.size)
        assertTrue(path.drop(1).dropLast(1).all { it.z == 3.0 || it.z == -2.0 })
    }

    /** 路徑中的 yaw 由起點平滑走到終點，且兩端保持原始 placement。 */
    @Test
    fun `path interpolates yaw and preserves endpoints`() {
        val start = placement(x = 0.5, z = -3.0, yaw = 350f)
        val end = placement(x = 0.5, z = 3.0, yaw = 170f)

        val path = TileWallPerimeterPath.oppositeSidePath(start, end, 0.5, 0.5)

        assertEquals(350f, path.first().yaw)
        assertEquals(170f, path.last().yaw)
        assertTrue(path[1].yaw != start.yaw && path[1].yaw != end.yaw)
    }

    /** 非 180 度朝向差不應被當成相對牆面路徑處理。 */
    @Test
    fun `non opposite yaw is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TileWallPerimeterPath.oppositeSidePath(
                start = placement(x = 0.5, z = -2.0, yaw = 0f),
                end = placement(x = 0.5, z = 2.0, yaw = 90f),
                centerX = 0.5,
                centerZ = 0.5,
            )
        }
    }

    /** 兩面牌牆位於相對桌邊時，planner 會選擇外緣路徑而不是穿越桌面。 */
    @Test
    fun `two opposite logical walls use perimeter planner`() {
        val context = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 64,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = MahjongTileWallSideLayout.resolve(
                arrangement = TileWallSideArrangement(TileWallSideReference.TABLE, listOf(0, 2)),
                dealerSide = MahjongTableSide.SOUTH,
            ),
            tileLayout = TableTileLayoutProfile.STANDARD,
            sideStacks = TileWallSideStacks.uniform(sideCount = 2, stacksPerSide = 17),
        )
        val decision = TileWallMotionPathPlanner.plan(
            context = context,
            start = TileWallPlacement(TileWallPosition(side = 0, stack = 8, layer = 0)),
            end = TileWallPlacement(TileWallPosition(side = 1, stack = 8, layer = 0)),
        )

        val completed = assertIs<TileWallMotionPathDecision.Completed>(decision)
        assertEquals(2, completed.segments.single().corners.size)
    }

    /**
     * 斜擺的牌牆在相鄰兩面之間轉角時，角點是順著牌牆方向畫出的外側角：從起點與終點各沿牌牆方向或垂直牌牆方向走到角點，
     * 不是沿桌子座標軸走。
     */
    @Test
    fun `tilted adjacent walls turn at a corner aligned with the walls`() {
        val context = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 64,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.EAST,
            sideLayout = MahjongTileWallSideLayout.resolve(
                arrangement = TileWallSideArrangement(TileWallSideReference.TABLE, listOf(0, 3, 2, 1)),
                dealerSide = MahjongTableSide.SOUTH,
            ),
            tileLayout = TableTileLayoutProfile(wallInset = 0.105, wallStagger = TableWallStagger.LEFT, wallYaw = TILT_DEGREES),
            sideStacks = TileWallSideStacks.uniform(sideCount = 4, stacksPerSide = 18),
        )
        val start = context.project(TileWallPlacement(TileWallPosition(side = 0, stack = 17, layer = 0)))
        val end = context.project(TileWallPlacement(TileWallPosition(side = 1, stack = 0, layer = 0)))

        val (cornerX, cornerZ) = TileWallPerimeterPath.adjacentSideCorner(start = start, end = end, centerX = 0.5, centerZ = 0.5)

        assertTrue(alignedWithWall(start, cornerX, cornerZ), "The leg from the start must follow the wall directions")
        assertTrue(alignedWithWall(end, cornerX, cornerZ), "The leg to the end must follow the wall directions")
        assertTrue(abs(cornerX - start.x) > TOLERANCE && abs(cornerZ - start.z) > TOLERANCE, "The leg must not follow the table axes")
    }

    /**
     * @return 從 [from] 到 ([x], [z]) 的方向沿著或垂直 [from] 所在的牌牆。
     */
    private fun alignedWithWall(from: MahjongTileWallPlacement, x: Double, z: Double): Boolean {
        val radians = from.yaw * PI / HALF_TURN_DEGREES
        val dx = x - from.x
        val dz = z - from.z
        val along = dx * cos(radians) + dz * sin(radians)
        val across = -dx * sin(radians) + dz * cos(radians)
        return minOf(abs(along), abs(across)) < TOLERANCE
    }

    private fun placement(x: Double, z: Double, yaw: Float): MahjongTileWallPlacement = MahjongTileWallPlacement(x = x, y = 64.0, z = z, yaw = yaw)

    private companion object {
        /** 浮點誤差容許值。牌的 yaw 是 Float，換算角度時有誤差。 */
        const val TOLERANCE: Double = 1e-5

        /** 台麻的牌牆斜擺角度。 */
        const val TILT_DEGREES: Double = 8.4375

        /** 半圈的角度。 */
        const val HALF_TURN_DEGREES: Double = 180.0
    }
}
