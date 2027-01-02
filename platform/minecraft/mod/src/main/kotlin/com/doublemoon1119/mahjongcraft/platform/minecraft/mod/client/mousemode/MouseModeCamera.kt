package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.eye
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.horizontalAngle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.verticalAngle
import net.minecraft.client.Camera
import kotlin.time.Duration

/**
 * 滑鼠模式的鏡頭。每一幀在原版決定好玩家的視角之後，把鏡頭移到牌桌上方。
 *
 * 只移動鏡頭，不移動玩家，也不改變玩家面向的方向。
 *
 * @property clock 計算兩幀之間經過多久的時鐘。
 */
class MouseModeCamera(private val clock: RealTimeClientMonotonicClock) {
    /** 鏡頭的移動。 */
    private val motion = TableCameraMotion()

    /** 上一幀的時間。鏡頭在玩家的視角時為 null。 */
    private var lastFrame: Duration? = null

    /** 鏡頭要停在哪裡。null 時回到玩家的視角。 */
    var target: CameraShot? = null

    /** 自己的手牌要移到鏡頭前面的哪裡。null 時回到桌上。 */
    var handTarget: HandCloseUp? = null

    /** 手牌的移動。 */
    private val handMotion = HandCloseUpMotion()

    /**
     * 自己的手牌這一刻離桌上的位置多遠。
     *
     * @param slide 手牌在桌上還要一起滑多遠才停好，見 [HandCloseUpMotion.follow]。
     * @return 要移動多少。
     */
    fun handOffset(slide: DiceAnimationVector): DiceAnimationVector {
        handMotion.follow(slide)
        return handMotion.offset
    }

    /** 自己的手牌這一刻離開桌上多少，0 為在桌上立直，1 為完全在鏡頭前面。 */
    val handProgress: Double get() = handMotion.progress

    /** 鏡頭是否不在玩家的視角，包含正在移回去的時候。 */
    val isAway: Boolean get() = motion.isActive

    /** 離開玩家的視角多少，0 為完全是玩家的視角，1 為完全是牌桌的鏡頭。 */
    val progress: Double get() = motion.progress

    /** 最近一幀畫出來的鏡頭。在玩家的視角時為 null。 */
    val current: CameraShot?
        get() = lastPose?.takeIf { motion.isActive }?.let { CameraShot(pose = it, fovDegrees = lastFov) }

    /** 最近一幀的位置與方向。 */
    private var lastPose: CameraPose? = null

    /** 最近一幀的視野角度。 */
    private var lastFov: Double = TableCameraFraming.FOV

    /** 立刻回到玩家的視角，不移動過去。 */
    fun cut() {
        target = null
        lastFrame = null
        lastPose = null
        motion.cut()
        handTarget = null
        handMotion.cut()
    }

    /**
     * 前進到這一幀，決定鏡頭的位置與方向。
     *
     * @param camera 原版已經放在玩家視角的鏡頭。
     * @return 鏡頭要移到哪裡。維持玩家的視角時為 null。
     */
    fun nextFrame(camera: Camera): CameraPose? {
        if (target == null && !motion.isActive) return null
        val now = clock.now()
        val elapsed = lastFrame?.let { now - it } ?: Duration.ZERO
        motion.advance(target, elapsed)
        handMotion.advance(handTarget?.offset?.takeIf { target != null }, elapsed)
        lastFrame = now.takeIf { motion.isActive }
        if (!motion.isActive) {
            handMotion.cut()
            return null
        }
        val position = camera.eye
        return motion.blend(
            player = CameraPose(
                x = position.x,
                y = position.y,
                z = position.z,
                yaw = camera.horizontalAngle.toDouble(),
                pitch = camera.verticalAngle.toDouble(),
            ),
        ).also { lastPose = it }
    }

    /**
     * 這一幀的視野角度。
     *
     * @param player 原版為玩家的視角決定的視野角度。
     * @return 視野角度。
     */
    fun fov(player: Double): Double = motion.blendFov(player).also { lastFov = it }
}
