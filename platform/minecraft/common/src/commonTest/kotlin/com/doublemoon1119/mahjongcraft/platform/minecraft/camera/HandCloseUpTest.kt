package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.restingCenterHeight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證手牌移到鏡頭前面之後在畫面上的位置與大小。 */
class HandCloseUpTest {
    /** 手牌留在桌上時整排中間的牌底。桌子中心在原點，座位在南方。 */
    private val foot = DiceAnimationVector(0.0, 0.0, 1.25)

    /** 內側桌緣旁的桌面。 */
    private val baseline = DiceAnimationVector(0.0, 0.0, 1.34)

    /** 手牌看起來放大到指定的倍率，左右置中。 */
    @Test
    fun `the hand grows in the middle of the screen`() {
        val shot = shot(zoom = 1.0)
        val closeUp = closeUp(shot, width = 1.7)
        val center = centerOf(tilt = 45.0)
        val (before, _) = checkNotNull(shot.screenPosition(center.x + 0.5, center.y, center.z, ASPECT))
        val (after, _) = checkNotNull(shot.screenPosition(center.x + closeUp.offset.x + 0.5, center.y + closeUp.offset.y, center.z + closeUp.offset.z, ASPECT))

        assertEquals(HandCloseUp.ENLARGEMENT, after / before, 1e-6)
        assertEquals(0.0, closeUp.right, 1e-9)
    }

    /** 不論傾斜多少、有沒有放大，手牌正面的下緣都與內側桌緣旁的桌面在畫面上同高。 */
    @Test
    fun `the hand lines up with the inner rim of the table`() {
        listOf(0.0, 30.0, 45.0).forEach { tilt ->
            listOf(0.6, 1.0, 1.6).forEach { zoom ->
                val shot = shot(zoom)
                val closeUp = closeUp(shot, width = 1.7, tilt = tilt)
                val angle = tilt * PI / 180
                val center = centerOf(tilt)
                val y = center.y - SIZE.height / 2 * cos(angle) + SIZE.depth / 2 * sin(angle)
                val z = center.z + SIZE.height / 2 * sin(angle) + SIZE.depth / 2 * cos(angle)
                val bottom = checkNotNull(shot.screenPosition(center.x + closeUp.offset.x, y + closeUp.offset.y, z + closeUp.offset.z, ASPECT)).second
                val expected = checkNotNull(shot.screenPosition(baseline.x, baseline.y, baseline.z, ASPECT)).second

                assertEquals(expected, bottom, 1e-6, "tilt $tilt, zoom $zoom")
                assertTrue(closeUp.top > bottom, "tilt $tilt, zoom $zoom")
            }
        }
    }

    /** 桌緣太低時手牌停在畫面下方，不會貼著邊緣。 */
    @Test
    fun `the hand never touches the bottom of the screen`() {
        val closeUp = closeUp(shot(zoom = 1.0), width = 1.7, baseline = DiceAnimationVector(0.0, 0.0, 1.9))

        assertEquals(HandCloseUp.LOWEST_BOTTOM, closeUp.bottom, 1e-9)
    }

    /** 會蓋住副露時手牌往左讓開，右端剛好停在副露旁邊。排在手牌前方的牌不影響手牌。 */
    @Test
    fun `the hand moves left of the called tiles`() {
        val shot = shot(zoom = 1.0)
        val free = closeUp(shot, width = 1.7)
        val middle = (free.bottom + free.top) / 2
        val above = closeUp(shot, width = 1.7, obstacles = listOf(HandCloseUp.Obstacle(left = 0.1, bottom = middle + 0.01)))
        assertEquals(free, above)

        val moved = closeUp(shot, width = 1.7, obstacles = listOf(HandCloseUp.Obstacle(left = 0.1, bottom = middle - 0.01)))
        val center = centerOf(tilt = 45.0)
        val end = shot.screenPosition(center.x + moved.offset.x + RIGHT_REACH, center.y + moved.offset.y, center.z + moved.offset.z, ASPECT)
        assertTrue(moved.right < 0.0, "The hand stays at ${moved.right}")
        assertEquals(0.1 - HandCloseUp.OBSTACLE_GAP, checkNotNull(end).first, 1e-6)
        assertEquals(free.bottom, moved.bottom, 1e-9)
    }

    /** 立牌右側與摸牌位置左側在畫面上的位置，與牌面上緣真正的位置相同，手牌往左讓開時也一樣。 */
    @Test
    fun `the ends of the hand are where the tiles are drawn`() {
        val shot = shot(zoom = 1.0)
        val free = closeUp(shot, width = 1.7)
        val moved = closeUp(shot, width = 1.7, obstacles = listOf(HandCloseUp.Obstacle(left = 0.1, bottom = free.bottom)))
        val center = centerOf(tilt = 45.0)
        val angle = 45.0 * PI / 180
        val y = center.y + SIZE.height / 2 * cos(angle) + SIZE.depth / 2 * sin(angle)
        val z = center.z - SIZE.height / 2 * sin(angle) + SIZE.depth / 2 * cos(angle)

        listOf(free, moved).forEach { closeUp ->
            listOf(STANDING_REACH to closeUp.standingRight, DRAWN_REACH to closeUp.drawnLeft).forEach { (reach, actual) ->
                val point = shot.screenPosition(center.x + closeUp.offset.x + reach, y + closeUp.offset.y, z + closeUp.offset.z, ASPECT)
                assertEquals(checkNotNull(point).first, actual, 1e-6)
            }
        }
        assertTrue(moved.standingRight < free.standingRight)
    }

    /** 張數多的手牌兩側仍留白，放大牌桌時手牌的大小不變。 */
    @Test
    fun `a wide hand stays on the screen at any zoom`() {
        val widths = listOf(1.0, 1.6).map { zoom ->
            val shot = shot(zoom)
            val closeUp = closeUp(shot, width = 2.1)
            val center = centerOf(tilt = 45.0)
            val edge = shot.screenPosition(center.x + closeUp.offset.x + 1.05, center.y + closeUp.offset.y, center.z + closeUp.offset.z, ASPECT)
            abs(checkNotNull(edge).first)
        }

        assertEquals(HandCloseUp.MAXIMUM_HALF_WIDTH, widths[0], 1e-6)
        assertEquals(widths[0], widths[1], 1e-6)
    }

    /** 移過去與移回來都是連續的，最後剛好回到桌上。 */
    @Test
    fun `the hand moves there and back smoothly`() {
        val motion = HandCloseUpMotion()
        val target = DiceAnimationVector(0.0, 1.0, 0.5)

        motion.advance(target, 16.milliseconds)
        assertTrue(motion.offset.y in 0.0..0.05, "The hand jumped to ${motion.offset}")
        motion.advance(target, 3.seconds)
        assertEquals(1.0, motion.offset.y, 1e-3)
        motion.advance(null, 16.milliseconds)
        assertTrue(motion.offset.y > 0.95, "The hand jumped to ${motion.offset}")
        motion.advance(null, 3.seconds)
        assertEquals(DiceAnimationVector(0.0, 0.0, 0.0), motion.offset)
    }

    /** 手牌在桌上滑動時，畫面上的位置直接靠近目標，不會滑過頭。 */
    @Test
    fun `a hand that slides on the table never overshoots`() {
        val motion = HandCloseUpMotion()
        motion.advance(DiceAnimationVector(0.0, 1.0, 0.5), 3.seconds)
        // 桌上的手牌要往左滑 0.6，畫面上只往左移 0.2，因此最後要往右補 0.4。
        val target = DiceAnimationVector(0.4, 1.0, 0.5)
        val shown = (0..100).map { frame ->
            val remaining = DiceAnimationVector((0.6 - frame * 0.05).coerceAtLeast(0.0), 0.0, 0.0)
            motion.follow(remaining)
            if (frame > 0) motion.advance(target, 16.milliseconds)
            motion.follow(remaining)
            remaining.x - 0.6 + motion.offset.x
        }

        assertEquals(0.0, shown.first(), 1e-3)
        assertEquals(-0.2, shown.last(), 1e-3)
        shown.zipWithNext().forEach { (before, after) -> assertTrue(after <= before + 1e-6, "The hand turned back from $before to $after") }
        assertTrue(shown.all { it >= -0.2 - 1e-6 }, "The hand overshot to ${shown.min()}")
    }

    /** 手牌還在桌上滑動時就離開滑鼠模式，畫面上的手牌不會往旁邊跳一下。 */
    @Test
    fun `a hand that goes back while it slides does not jump`() {
        val motion = HandCloseUpMotion()
        motion.advance(DiceAnimationVector(0.0, 1.0, 0.5), 3.seconds)
        val shown = (0..100).map { frame ->
            val remaining = DiceAnimationVector((0.6 - frame * 0.05).coerceAtLeast(0.0), 0.0, 0.0)
            motion.follow(remaining)
            if (frame > 0) motion.advance(DiceAnimationVector(0.4, 1.0, 0.5).takeIf { frame < 4 }, 16.milliseconds)
            motion.follow(remaining)
            remaining.x - 0.6 + motion.offset.x
        }

        shown.zipWithNext().forEach { (before, after) -> assertTrue(abs(after - before) < 0.06, "The hand jumped from $before to $after") }
        assertEquals(-0.6, shown.last(), 0.05)
    }

    /** 胡牌時手牌在自摸那張倒下之前就回到桌上立直，不會還在移動就開始倒牌。 */
    @Test
    fun `the hand stands on the table again before the winning tile falls`() {
        val motion = HandCloseUpMotion()
        motion.advance(DiceAnimationVector(0.0, 1.0, 0.5), 3.seconds)
        assertEquals(1.0, motion.progress, 1e-3)

        motion.advance(null, 50.milliseconds * (MahjongTileMotionTimings.WIN_WINNING_TILE_LAYDOWN_DELAY_TICKS - NETWORK_TICKS))

        assertTrue(motion.progress < 0.01, "The hand still leans by ${motion.progress}")
        assertTrue(motion.offset.y < 0.01, "The hand is still ${motion.offset} away from the table")
    }

    /** 從南方座位看著原點的牌桌。 */
    private fun shot(zoom: Double): CameraShot = TableCameraFraming.of(TableCameraView(aspect = ASPECT, zoom = zoom)).shot(centerX = 0.0, tabletopY = 0.0, centerZ = 0.0, seatYaw = 180.0)

    /** 傾斜後牌的中心留在桌上時的位置。 */
    private fun centerOf(tilt: Double): DiceAnimationVector = foot.copy(y = foot.y + restingCenterHeight(tilt.toFloat(), SIZE.height, SIZE.depth))

    /** 指定寬度、傾斜與障礙的手牌。 */
    private fun closeUp(
        shot: CameraShot,
        width: Double,
        tilt: Double = 45.0,
        baseline: DiceAnimationVector = this.baseline,
        obstacles: List<HandCloseUp.Obstacle> = emptyList(),
    ): HandCloseUp = HandCloseUp.of(
        shot = shot,
        normalShot = shot(zoom = 1.0),
        row = HandCloseUpRow(foot = foot, seatYaw = 180.0, tiltDegrees = tilt, width = width, standingReach = STANDING_REACH, drawnReach = DRAWN_REACH, rightReach = RIGHT_REACH, tileSize = SIZE),
        baseline = baseline,
        obstacles = obstacles,
        aspect = ASPECT,
    )

    private companion object {
        /** 畫面寬度除以高度。 */
        const val ASPECT: Double = 16.0 / 9.0

        /** 用戶端比伺服器晚多少 tick 才知道胡牌。 */
        const val NETWORK_TICKS: Int = 3

        /** 從中間到最右邊那張立牌右側的距離。 */
        const val STANDING_REACH: Double = 0.7

        /** 從中間到摸牌位置左側的距離。 */
        const val DRAWN_REACH: Double = 0.75

        /** 手牌中間到右端的距離。 */
        const val RIGHT_REACH: Double = 0.5

        /** 一張牌的大小。 */
        val SIZE: MahjongTileSize = MahjongTileSize.BASE
    }
}
