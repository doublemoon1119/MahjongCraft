package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證跟著整排手牌傾斜與移動的牌，在加入與離開手牌時保持連續。 */
class HandPoseMotionTest {
    /** 一直在手上的牌。 */
    private val kept = Uuid.random()

    /** 後來離開或加入的牌。 */
    private val moving = Uuid.random()

    /** 立在手上的牌完全傾斜並移動指定的距離。 */
    @Test
    fun `standing tiles lean back and move with the row`() {
        val posed = HandPoseMotion().pose(hand(kept), time = 0.0, tilt = TILT, offset = OFFSET) { shown(y = 1.0) }

        assertEquals(TILT, posed.getValue(kept).poseDegrees)
        assertEquals(1.0 + OFFSET.y, posed.getValue(kept).position.y, TOLERANCE)
    }

    /** 打出的牌從手牌所在的地方開始，漸漸回到桌上的樣子，最後不再跟著手牌。 */
    @Test
    fun `a discarded tile returns to the table gradually`() {
        val motion = HandPoseMotion()
        motion.pose(hand(kept, moving), time = 0.0, tilt = TILT, offset = OFFSET) { shown(y = 1.0) }

        val heights = listOf(0.0, 2.0, 4.0, 6.0).map { time ->
            motion.pose(hand(kept), time = time, tilt = TILT, offset = OFFSET) { shown(y = 1.0) }.getValue(moving).position.y
        }

        assertEquals(1.0 + OFFSET.y, heights.first(), TOLERANCE)
        assertEquals(heights.sortedDescending(), heights)
        assertTrue(moving !in motion.pose(hand(kept), time = 20.0, tilt = TILT, offset = OFFSET) { shown(y = 1.0) })
    }

    /** 摸到的牌出現時已經在手牌旁邊，離手牌的高度比桌上共用的高度小。 */
    @Test
    fun `a drawn tile appears just above the row`() {
        val motion = HandPoseMotion()
        motion.pose(hand(kept), time = 0.0, tilt = 0f, offset = OFFSET) { shown(y = 1.0) }
        val unseen = hand(kept, moving).copy(unseenIds = setOf(moving))
        assertTrue(moving !in motion.pose(unseen, time = 1.0, tilt = 0f, offset = OFFSET) { if (it == moving) null else shown(y = 1.0) })

        val appeared = motion.pose(hand(kept, moving), time = 2.0, tilt = 0f, offset = OFFSET) { shown(y = if (it == moving) 2.0 else 1.0) }

        val height = appeared.getValue(moving).position.y - (1.0 + OFFSET.y)
        assertTrue(height > 0.0 && height < 0.5, "height $height")
    }

    /** 鳴出的牌先在手牌原本的位置升起，不會馬上跳到桌上的位置。 */
    @Test
    fun `a called tile leaves from where it stood`() {
        val motion = HandPoseMotion()
        motion.pose(hand(kept, moving), time = 0.0, tilt = 0f, offset = OFFSET) { shown(y = 1.0) }
        val called = hand(kept).copy(laidIds = setOf(moving))

        val start = motion.pose(called, time = 0.0, tilt = 0f, offset = OFFSET) { shown(y = 1.0, x = if (it == moving) FAR else 0.0) }
        assertEquals(OFFSET.x, start.getValue(moving).position.x, TOLERANCE)

        val end = motion.pose(called, time = 7.5, tilt = 0f, offset = OFFSET) { shown(y = 1.0, x = if (it == moving) FAR else 0.0) }
        assertEquals(FAR, end.getValue(moving).position.x, TOLERANCE)
    }

    /** 清除之後，下一次的手牌直接完全跟著移動，原本的牌不再離開。 */
    @Test
    fun `clearing forgets the previous hand`() {
        val motion = HandPoseMotion()
        motion.pose(hand(kept), time = 0.0, tilt = TILT, offset = OFFSET) { shown(y = 1.0) }
        motion.clear()

        val posed = motion.pose(hand(moving), time = 1.0, tilt = TILT, offset = OFFSET) { shown(y = 1.0) }

        assertEquals(setOf(moving), posed.keys)
        assertEquals(TILT, posed.getValue(moving).poseDegrees)
    }

    /** 立著 [tiles] 的手牌。 */
    private fun hand(vararg tiles: Uuid): HandPoseMotion.Hand = HandPoseMotion.Hand(
        standingIds = tiles.toSet(),
        unseenIds = emptySet(),
        laidIds = emptySet(),
        restingY = 1.0,
    )

    /** 一張立著的牌在桌上的樣子。 */
    private fun shown(y: Double, x: Double = 0.0): HandPoseMotion.ShownTile = HandPoseMotion.ShownTile(
        transform = TileDisplayTransform(position = DiceAnimationVector(x, y, 0.0), yawDegrees = 0f, poseDegrees = 0f),
        size = MahjongTileSize.BASE,
    )

    private companion object {
        /** 手牌往後傾斜的角度。 */
        const val TILT: Float = 45f

        /** 離手牌很遠的位置。 */
        const val FAR: Double = 5.0

        /** 計算誤差。 */
        const val TOLERANCE: Double = 1e-9

        /** 整排手牌移動多少。 */
        val OFFSET: DiceAnimationVector = DiceAnimationVector(x = 0.25, y = 0.5, z = 1.0)
    }
}
