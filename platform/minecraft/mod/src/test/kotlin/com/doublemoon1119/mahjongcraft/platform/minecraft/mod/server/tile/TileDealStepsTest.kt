package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證開局發牌時，從牌牆上下兩層拿的牌怎麼抬起與落下。 */
class TileDealStepsTest {
    /** 抬起時兩層維持原本的高度差，落下時從手牌上方同一個高度開始，也同時開始。 */
    @Test
    fun `tiles of both wall layers drop from the same height`() {
        val lower = dealSteps(wallY = TABLE_Y)
        val upper = dealSteps(wallY = TABLE_Y + MahjongTileSize.BASE.depth)
        val (lowerLift, lowerDrop) = lower.filterIsInstance<AnimationStep.PlayMotion>()
        val (upperLift, upperDrop) = upper.filterIsInstance<AnimationStep.PlayMotion>()
        val (lowerPeak, upperPeak) = listOf(lower, upper).map { steps -> steps.filterIsInstance<AnimationStep.Teleport>().first().y }

        assertEquals(lowerLift, upperLift)
        assertEquals(MahjongTileSize.BASE.depth, upperPeak - lowerPeak, TOLERANCE)
        assertEquals(lowerDrop, upperDrop)
        assertEquals(lower.filterIsInstance<AnimationStep.WaitUntil>(), upper.filterIsInstance<AnimationStep.WaitUntil>())
    }

    /**
     * 建立一張牌的發牌步驟。
     *
     * @param wallY 牌在牌牆中的高度。
     * @return 發牌步驟。
     */
    private fun dealSteps(wallY: Double): List<AnimationStep<MahjongTilePose>> = TileAnimationSteps.dealSteps(
        current = MahjongTileWallPlacement(1.0, wallY, 2.0, 90.0f),
        tileSize = MahjongTileSize.BASE,
        finalPlacement = HAND,
        postFlipPlacement = HAND,
        liftAbsoluteGameTime = 100L,
        flipAbsoluteGameTime = 200L,
        playDealSound = false,
        playFlipSound = false,
        endPose = MahjongTilePose.STANDING,
        fromWall = true,
    )

    private companion object {
        /** 桌面高度。 */
        const val TABLE_Y = 1.0

        /** 高度比較的容許誤差。 */
        const val TOLERANCE = 1.0e-9

        /** 牌在手牌中的位置。 */
        val HAND = MahjongTileWallPlacement(0.5, TABLE_Y, 0.5, 0.0f)
    }
}
