package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.sampled
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/** 以實際的走道位置驗證交給其他玩家的牌繞過桌子中央時，不碰到中央保留區，也不碰到牌牆。 */
class PassingLanePathTest {
    /** 交給下家、對家與上家的三張牌，整段路線都在桌子中央保留區與牌牆之間。 */
    @Test
    fun `passed tiles stay between the reserved centre and the wall`() {
        val layout = TableTileLayoutProfile.STANDARD
        val size = layout.tileSize
        val centre = MahjongTileTableLayout.passingLane(controllerX = 0, controllerZ = 0)
        val reserved = MahjongTileTableLayout.TABLE_CENTER_RESERVED_SIZE / 2.0
        val wall = MahjongTileTableLayout.wallOuterFace(MahjongTileTableLayout.STANDARD_WALL_STACKS_PER_SIDE, layout) - size.height

        for (receiver in 1..3) {
            for (index in 0 until TILES) {
                PassingLanePath.segment(lanePlacement(seat = 0, index), lanePlacement(receiver, index), centre).sampled().forEach { tile ->
                    val x = tile.x - centre.centerX
                    val z = tile.z - centre.centerZ
                    assertTrue(corners(x, z, tile.yaw, size).none { (cx, cz) -> abs(cx) < reserved && abs(cz) < reserved }, "A tile corner enters the reserved centre at $tile.")
                    assertTrue(reservedCorners(reserved).none { (cx, cz) -> inside(cx - x, cz - z, tile.yaw, size) }, "A tile covers a corner of the reserved centre at $tile.")
                    assertTrue(corners(x, z, tile.yaw, size).all { (cx, cz) -> abs(cx) < wall && abs(cz) < wall }, "A tile reaches the wall at $tile.")
                }
            }
        }
    }

    /**
     * 標準桌面上一張走道牌的位置。
     *
     * @param seat 持有人的座位。
     * @param index 牌在走道上的順序。
     * @return 位置與朝向。
     */
    private fun lanePlacement(seat: Int, index: Int): MahjongTileWallPlacement = MahjongTileTableLayout.passingLanePlacement(
        controllerX = 0,
        controllerY = 0,
        controllerZ = 0,
        tableFacing = MahjongTableFacing.NORTH,
        seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
        tileLayout = TableTileLayoutProfile.STANDARD,
        seatIndex = seat,
        tileCount = TILES,
        tileIndex = index,
    )

    /**
     * 躺平的牌四個角相對桌心的位置。
     *
     * @param x 牌中心的 X。
     * @param z 牌中心的 Z。
     * @param yaw 牌的朝向。
     * @param size 牌的大小。
     * @return 四個角。
     */
    private fun corners(x: Double, z: Double, yaw: Float, size: MahjongTileSize): List<Pair<Double, Double>> {
        val radians = yaw * PI / 180.0
        return listOf(-1, 1).flatMap { along ->
            listOf(-1, 1).map { across ->
                val dx = along * size.width / 2.0
                val dz = across * size.height / 2.0
                x + dx * cos(radians) - dz * sin(radians) to z + dx * sin(radians) + dz * cos(radians)
            }
        }
    }

    /**
     * 中央保留區的四個角。
     *
     * @param half 保留區邊長的一半。
     * @return 四個角。
     */
    private fun reservedCorners(half: Double): List<Pair<Double, Double>> = listOf(half to half, half to -half, -half to half, -half to -half)

    /**
     * 一點是否在躺平的牌的範圍內。
     *
     * @param dx 相對牌中心的 X。
     * @param dz 相對牌中心的 Z。
     * @param yaw 牌的朝向。
     * @param size 牌的大小。
     * @return 在範圍內時為 true。
     */
    private fun inside(dx: Double, dz: Double, yaw: Float, size: MahjongTileSize): Boolean {
        val radians = yaw * PI / 180.0
        val along = dx * cos(radians) + dz * sin(radians)
        val across = -dx * sin(radians) + dz * cos(radians)
        return abs(along) < size.width / 2.0 && abs(across) < size.height / 2.0
    }

    private companion object {
        /** 一次交出的牌數。 */
        const val TILES = 3
    }
}
