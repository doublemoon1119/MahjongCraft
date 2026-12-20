package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize

/**
 * 牌背朝上平放的牌翻成牌面朝上的「起飛→翻面→落下」步驟，例如翻開牌牆上的寶牌指示牌，或和牌時翻開贏家的暗槓。
 *
 * - 牌原地往上抬起，水平位置與朝向不變。
 * - 在半空中從 [TilePose.FACE_DOWN] 轉成 [TilePose.FACE_UP]，以 180 度旋轉插值，不是瞬間換面。
 * - 再落回原位。牌已經在最後的位置，整段只有高度在變，不需要隱形再傳送到新座標的轉場。
 * - 翻面這段的旋轉套用與位移相同的 ease-out 曲線（[AnimationStep.PlayMotion.easeRotation]）。純線性旋轉在接到落下時會突然停住，
 *   與位移的減速收尾不一致。
 * - 時長比其他牌的動作長：翻牌時沒有其他牌同時移動分散注意力，需要單獨看得清楚。
 */
object TileRevealFlipSteps {
    /** 起飛的高度，相對牌原本位置的世界 Y 偏移。這是標準大小的牌使用的高度，其他大小依牌的高度等比換算。 */
    const val LIFT_HEIGHT: Double = 0.4

    /** 起飛的時長。 */
    const val LIFT_DURATION_TICKS: Int = 8

    /** 在半空中翻面的時長。 */
    const val FLIP_DURATION_TICKS: Int = 8

    /** 落下的時長。 */
    const val DROP_DURATION_TICKS: Int = 8

    /** 從起飛到落回原位的總時長。 */
    const val DURATION_TICKS: Int = LIFT_DURATION_TICKS + FLIP_DURATION_TICKS + DROP_DURATION_TICKS

    /**
     * 立刻開始的翻牌步驟。
     *
     * @param x 牌的世界 X 座標。
     * @param y 牌原本的世界 Y 座標。
     * @param z 牌的世界 Z 座標。
     * @param yaw 牌的水平朝向。
     * @param size 這張牌的大小，決定起飛的高度。
     * @param soundGameTime 翻牌聲的絕對播放 tick，通常是起飛結束、開始翻面的時刻。null 時不播放，例如同一批翻開的牌只讓其中一張播放。
     * @return 起飛、翻面與落下的步驟。
     */
    fun steps(
        x: Double,
        y: Double,
        z: Double,
        yaw: Float,
        size: MahjongTileSize,
        soundGameTime: Long?,
    ): List<AnimationStep<TilePose>> {
        val peakY = y + MahjongTileMotionTimings.scaledHeight(LIFT_HEIGHT, size)
        return buildList {
            add(AnimationStep.Teleport(x, peakY, z, yaw))
            add(
                element = AnimationStep.PlayMotion(
                    durationTicks = LIFT_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = y - peakY,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = TilePose.FACE_DOWN.rotationDegrees,
                    endPoseRotationDegrees = TilePose.FACE_DOWN.rotationDegrees,
                ),
            )
            if (soundGameTime != null) add(flipSound(soundGameTime))
            add(AnimationStep.Custom(TilePose.FACE_UP))
            add(
                element = AnimationStep.PlayMotion(
                    durationTicks = FLIP_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = 0.0,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = TilePose.FACE_DOWN.rotationDegrees,
                    endPoseRotationDegrees = TilePose.FACE_UP.rotationDegrees,
                    easeRotation = true,
                ),
            )
            add(AnimationStep.Teleport(x, y, z, yaw))
            add(
                element = AnimationStep.PlayMotion(
                    durationTicks = DROP_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = peakY - y,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = TilePose.FACE_UP.rotationDegrees,
                    endPoseRotationDegrees = TilePose.FACE_UP.rotationDegrees,
                ),
            )
        }
    }

    /**
     * 翻牌聲，只在預定時刻附近有效。
     *
     * @param gameTime 預定播放的絕對遊戲 tick。
     * @return 聲音步驟。
     */
    private fun flipSound(gameTime: Long): AnimationStep.PlaySound = AnimationStep.PlaySound(
        soundId = MahjongAnimationSounds.WALL_REVEAL,
        volume = FLIP_SOUND_VOLUME,
        pitch = 1.0f,
        playAtGameTime = gameTime,
        expiresAtGameTime = gameTime + MahjongAnimationSounds.EVENT_GRACE_TICKS,
    )

    /** 翻牌聲的音量。 */
    private const val FLIP_SOUND_VOLUME: Float = 0.7f
}
