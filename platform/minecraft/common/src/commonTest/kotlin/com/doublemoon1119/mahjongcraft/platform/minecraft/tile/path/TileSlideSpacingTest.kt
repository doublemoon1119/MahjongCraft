package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.PassingLanePath
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證一起平移的牌同時抵達、途中維持間距，轉過桌角時不停頓。 */
class TileSlideSpacingTest {
    /** 交給相鄰玩家與對家的三張牌，途中間距維持一張牌寬。 */
    @Test
    fun `passed tiles keep their spacing round the corners`() {
        listOf(1, 2).forEach { quarterTurns ->
            val slides = listOf(-1, 0, 1).map { index -> passedTile(index * TILE_WIDTH, quarterTurns) }

            assertEquals(1, slides.map { it.durationTicks }.distinct().size)
            assertEquals(quarterTurns, slides.first().corners.size)
            assertSpacing(slides, 0.95..1.01)
        }
    }

    /** 牌牆的牌一起移動相同墩數時，不論離桌角多遠，有沒有轉過桌角，都同時抵達，不會疊在一起或拉開。 */
    @Test
    fun `wall tiles that move the same distance arrive together`() {
        val slides = (0..9).map { stack -> wallTile(from = 1.05 - stack * TILE_WIDTH, distance = 0.7) }

        assertEquals(setOf(0, 1), slides.map { it.corners.size }.toSet())
        assertEquals(1, slides.map { it.durationTicks }.distinct().size)
        assertSpacing(slides, 0.6..1.05)
    }

    /** 移動途中維持等速，只在出發與抵達時變慢，經過轉折點時不停頓。 */
    @Test
    fun `a slide does not stop at the corners`() {
        val positions = passedTile(offset = 0.0, quarterTurns = 2).sampled()
        val speeds = positions.zipWithNext(::distance)
        val cruising = speeds.subList(speeds.size / 4, speeds.size * 3 / 4)

        assertTrue(cruising.min() > cruising.max() * 0.95, "The speed changes from ${cruising.min()} to ${cruising.max()} on the way.")
        assertTrue(speeds.first() < cruising.min() / 2 && speeds.last() < cruising.min() / 2, "The tile starts and stops gently.")
    }

    /**
     * 每一刻相鄰兩張牌的間距都在範圍內。
     *
     * @param slides 依排列順序的牌，時長相同。
     * @param allowed 允許的間距，以牌寬為單位。
     */
    private fun assertSpacing(slides: List<TileWallMotionSegment>, allowed: ClosedFloatingPointRange<Double>) {
        slides.map { it.sampled() }.zipWithNext { first, second ->
            first.zip(second).forEachIndexed { sample, (a, b) ->
                val gap = distance(a, b) / TILE_WIDTH
                assertTrue(gap in allowed, "The tiles are $gap tile widths apart at tick ${sample.toDouble() / SAMPLES_PER_TICK}.")
            }
        }
    }

    /**
     * 交給其他玩家的一張牌在空中滑行的路徑。
     *
     * @param offset 牌在走道上偏離中央的距離。
     * @param quarterTurns 繞過的桌角數，1 為相鄰玩家，2 為對家。
     * @return 滑行的路徑段。
     */
    private fun passedTile(offset: Double, quarterTurns: Int): TileWallMotionSegment {
        val from = MahjongTileWallPlacement(offset, 1.0, LANE, 0.0f)
        val to = when (quarterTurns) {
            1 -> MahjongTileWallPlacement(-LANE, 1.0, offset, 90.0f)
            else -> MahjongTileWallPlacement(-offset, 1.0, -LANE, 180.0f)
        }
        return PassingLanePath.segments(from, to, PassingLane(0.0, 0.0), liftHeight = 0.2).single { it.corners.isNotEmpty() }
    }

    /**
     * 牌牆的一張牌沿著牆滑行的路徑，桌角在 `(LANE, LANE)`。
     *
     * @param from 起點沿牆的座標。
     * @param distance 沿牆移動的距離，超過桌角的部分轉到下一面。
     * @return 滑行的路徑段。
     */
    private fun wallTile(from: Double, distance: Double): TileWallMotionSegment {
        val start = MahjongTileWallPlacement(from, 1.0, LANE, 0.0f)
        val beyond = from + distance - LANE
        val vertices = if (beyond <= 0.0) {
            listOf(start, start.copy(x = from + distance))
        } else {
            listOf(start, start.copy(x = LANE), MahjongTileWallPlacement(LANE, 1.0, LANE - beyond, 270.0f))
        }
        return TileWallMotionSegment.along(vertices, ticksPerBlock = 16.0)
    }

    /**
     * 兩個位置的水平距離。
     *
     * @param first 第一個位置。
     * @param second 第二個位置。
     * @return 直線距離。
     */
    private fun distance(first: MahjongTileWallPlacement, second: MahjongTileWallPlacement): Double = hypot(second.x - first.x, second.z - first.z)

    private companion object {
        /** 走道與牌牆離桌心的距離。 */
        const val LANE = 1.1

        /** 相鄰兩張牌的間距。 */
        val TILE_WIDTH = MahjongTileSize.BASE.width
    }
}
