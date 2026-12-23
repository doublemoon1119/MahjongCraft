package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileAnimationSampler
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement

/** 每個 tick 取樣的次數，比一般畫面更新更密。 */
internal const val SAMPLES_PER_TICK = 10

/**
 * 逐格算出這段路徑播放時的樣子，包含起點與終點。
 *
 * @return 依時間排列的位置與朝向，每個 tick 取樣 [SAMPLES_PER_TICK] 次。
 */
internal fun TileWallMotionSegment.sampled(): List<MahjongTileWallPlacement> {
    val steps = listOf(AnimationStep.WaitUntil(0L)) + animationSteps(poseRotationDegrees = 0.0f)
    return (0..durationTicks * SAMPLES_PER_TICK).map { sample ->
        TileAnimationSampler.sample(steps, start, TilePose.FACE_DOWN, sample.toDouble() / SAMPLES_PER_TICK).placement
    }
}
