package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證手牌傾斜的角度，以及傾斜的牌選得到的範圍。 */
class TileTiltTest {
    /** 標準大小的牌。 */
    private val size = MahjongTileSize.BASE

    /** 直立的牌剛好傾斜指定角度，躺平的牌不變。 */
    @Test
    fun `only standing tiles are tilted`() {
        assertEquals(45.0f, tile(pose = 0.0f).tilted(45.0f).poseDegrees)
        assertEquals(90.0f, tile(pose = 90.0f).tilted(45.0f).poseDegrees)
        assertEquals(-90.0f, tile(pose = -90.0f).tilted(45.0f).poseDegrees)
        assertEquals(0.0f, tile(pose = 0.0f).tilted(0.0f).poseDegrees)
    }

    /** 攤開時從直立轉到牌面朝上，已經平放的牌不變。 */
    @Test
    fun `laying a tile turns it face up in place`() {
        val standing = tile(pose = 0.0f)

        assertEquals(standing, standing.laidFaceUp(0.0))
        assertEquals(standing.copy(poseDegrees = 45.0f), standing.laidFaceUp(0.5))
        assertEquals(standing.copy(poseDegrees = 90.0f), standing.laidFaceUp(1.0))
        assertEquals(tile(pose = 90.0f), tile(pose = 90.0f).laidFaceUp(0.5))
    }

    /** 從同一排拿出來的牌往牌面的方向移動，移動一個牌厚就不再碰到原本的位置。 */
    @Test
    fun `a pulled out tile leaves its row towards the face`() {
        listOf(0.0f, 90.0f, 135.0f, 180.0f).forEach { yaw ->
            val start = tile(pose = 0.0f).copy(yawDegrees = yaw).tilted(45.0f)
            val height = restingCenterHeight(45.0f, size.height, size.depth)

            /** 移出指定的牌厚後，牌的中心是否還在原本的牌裡面。 */
            fun isInside(ratio: Double): Boolean {
                val center = start.pulledOut(size.depth * ratio).position.let { it.copy(y = it.y + height) }
                return start.hitProgress(size, center, center) != null
            }
            assertTrue(isInside(0.49), "yaw $yaw")
            assertTrue(!isInside(0.51), "yaw $yaw")
            assertTrue(start.pulledOut(size.depth).position.y > start.position.y, "yaw $yaw")
        }
    }

    /** 沿著牌面往上移動一個牌高時，剛好接在原本的牌上面，不論牌朝向哪裡。 */
    @Test
    fun `moving along the face stays in the same plane`() {
        listOf(0.0f, 90.0f, 135.0f, 180.0f).forEach { yaw ->
            val start = tile(pose = 0.0f).copy(yawDegrees = yaw).tilted(45.0f)
            val moved = start.raisedAlongFace(degrees = 45.0, distance = size.height)
            val center = start.position.copy(y = start.position.y + restingCenterHeight(45.0f, size.height, size.depth))

            /** 往移動方向走這個比例的地方是否在原本的牌裡面。 */
            fun isInside(ratio: Double): Boolean {
                val point = DiceAnimationVector(
                    x = center.x + (moved.position.x - start.position.x) * ratio,
                    y = center.y + (moved.position.y - start.position.y) * ratio,
                    z = center.z + (moved.position.z - start.position.z) * ratio,
                )
                return start.hitProgress(size, point, point) != null
            }
            assertTrue(moved.position.y > start.position.y, "yaw $yaw")
            assertTrue(isInside(0.49), "The path leaves the face at yaw $yaw")
            assertTrue(!isInside(0.51), "The path is too short at yaw $yaw")
        }
    }

    /** 垂直抬起的高度全部改成沿著牌面，離手牌的距離不變；沒有抬起時不變。 */
    @Test
    fun `a vertical lift turns into a move along the face`() {
        val resting = tile(pose = 0.0f)
        val lifted = resting.copy(position = resting.position.copy(y = resting.position.y + 0.2))

        assertEquals(resting, resting.liftedAlongFace(restingY = resting.position.y, degrees = 45.0, weight = 1.0))
        assertEquals(lifted, lifted.liftedAlongFace(restingY = resting.position.y, degrees = 45.0, weight = 0.0))
        val expected = resting.raisedAlongFace(degrees = 45.0, distance = 0.2).position
        val actual = lifted.liftedAlongFace(restingY = resting.position.y, degrees = 45.0, weight = 1.0).position
        assertEquals(expected.x, actual.x, 1e-9)
        assertEquals(expected.y, actual.y, 1e-9)
        assertEquals(expected.z, actual.z, 1e-9)
    }

    /** 往左右倒的牌傾斜後，旋轉軸垂直於牌面，不論牌朝向哪裡。 */
    @Test
    fun `a sideways lean turns within the tilted face`() {
        listOf(0.0f, 90.0f, 135.0f, 180.0f).forEach { yaw ->
            val radians = yaw * PI / 180
            val leaning = tile(pose = 0.0f).copy(yawDegrees = yaw, lean = TileLean(axisX = sin(radians), axisZ = -cos(radians), degrees = 15.0f))
            val lean = leaning.tilted(45.0f).lean
            val upward = leaning.raisedAlongFace(degrees = 45.0, distance = 1.0).position.let { moved ->
                Triple(moved.x - leaning.position.x, moved.y - leaning.position.y, moved.z - leaning.position.z)
            }

            assertEquals(15.0f, lean.degrees)
            assertEquals(1.0, lean.axisX * lean.axisX + lean.axisY * lean.axisY + lean.axisZ * lean.axisZ, 1e-9)
            assertEquals(0.0, lean.axisX * upward.first + lean.axisY * upward.second + lean.axisZ * upward.third, 1e-9, "yaw $yaw")
        }
    }

    /** 從蓋著翻起到攤開，角度一路增加，沒有跳動。 */
    @Test
    fun `turning a tile stays continuous while tilted`() {
        val poses = (-90..90).map { tile(pose = it.toFloat()).tilted(45.0f).poseDegrees }

        poses.zipWithNext().forEach { (before, after) -> assertTrue(after - before in 0.0f..2.0f, "$before -> $after") }
    }

    /** 直立時中心在半個牌高，躺平時在半個牌厚。 */
    @Test
    fun `a tile rests on the table at any angle`() {
        assertEquals(size.height / 2, restingCenterHeight(0.0f, size.height, size.depth), 1e-9)
        assertEquals(size.depth / 2, restingCenterHeight(90.0f, size.height, size.depth), 1e-9)
        assertEquals(size.depth / 2, restingCenterHeight(-90.0f, size.height, size.depth), 1e-9)
    }

    /** 從正上方往下看傾斜的整排牌時，每個位置只選得到一張。 */
    @Test
    fun `neighbouring tilted tiles do not overlap`() {
        val step = size.width + size.padding
        val row = (0..4).map { tile(x = it * step, pose = 45.0f) }

        (0..4).forEach { index ->
            val hits = row.mapIndexedNotNull { other, tile -> other.takeIf { tile.hitProgress(size, above(index * step), below(index * step)) != null } }
            assertEquals(listOf(index), hits)
        }
        assertNull(row[0].hitProgress(size, above(step / 2), below(step / 2)))
    }

    /** 傾斜的牌往背後倒，牌面朝向前方與上方。 */
    @Test
    fun `a tilted tile leans away from its face`() {
        val tilted = tile(pose = 45.0f)
        val top = restingCenterHeight(45.0f, size.height, size.depth) * 2 - 0.01
        val hit = assertNotNull(tilted.hitProgress(size, DiceAnimationVector(0.0, top, 1.0), DiceAnimationVector(0.0, top, -1.0)))
        val z = 1.0 - 2 * hit

        // 朝向 0 度的牌面向南方（+Z），頂端往北方倒。
        assertTrue(z < 0.0, "The top edge is at $z")
    }

    /** 線碰到牌的最近一面。線不夠長時沒有碰到。 */
    @Test
    fun `the nearest face is hit`() {
        val upright = tile(pose = 0.0f)
        val middle = size.height / 2
        val hit = assertNotNull(upright.hitProgress(size, DiceAnimationVector(0.0, middle, 1.0), DiceAnimationVector(0.0, middle, -1.0)))

        assertEquals((1.0 - size.depth / 2) / 2, hit, 1e-9)
        assertNull(upright.hitProgress(size, DiceAnimationVector(0.0, middle, 1.0), DiceAnimationVector(0.0, middle, 0.5)))
    }

    /** 位於桌面高度 0、朝向 0 度的牌。 */
    private fun tile(x: Double = 0.0, pose: Float): TileDisplayTransform = TileDisplayTransform(position = DiceAnimationVector(x, 0.0, 0.0), yawDegrees = 0.0f, poseDegrees = pose)

    /** 牌正上方的一點。 */
    private fun above(x: Double): DiceAnimationVector = DiceAnimationVector(x, 1.0, 0.0)

    /** 牌正下方的一點。 */
    private fun below(x: Double): DiceAnimationVector = DiceAnimationVector(x, -1.0, 0.0)
}
