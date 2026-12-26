package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.abs
import kotlin.time.Duration

/**
 * 讓整排手牌在桌上與鏡頭前面之間平順移動。目標中途改變時從當下的位置繼續。
 *
 * 手牌只在鏡頭前面時往後傾斜，回到桌上的同時立直。
 */
class HandCloseUpMotion {
    /** X 方向移動了多少。 */
    private val x = SmoothedValue(RATE)

    /** Y 方向移動了多少。 */
    private val y = SmoothedValue(RATE)

    /** Z 方向移動了多少。 */
    private val z = SmoothedValue(RATE)

    /** 離開桌上多少。 */
    private val raised = SmoothedValue(RATE)

    /** 手牌在桌上還要一起滑多遠才停好。 */
    private var slide: DiceAnimationVector = DiceAnimationVector.ZERO

    /** 離開桌上多少，0 為在桌上立直，1 為完全在鏡頭前面。 */
    val progress: Double get() = raised.value

    /** 目前離桌上的位置多遠。 */
    val offset: DiceAnimationVector get() = DiceAnimationVector(x.value, y.value, z.value)

    /**
     * 鳴牌後手牌在桌上一起滑到新的位置時，抵銷這段滑動。手牌因此只在畫面上直接移到新的位置，不會先滑過頭再回來。
     *
     * @param remaining 手牌這一刻離桌上停好的位置多遠。沒有滑動時為零。
     */
    fun follow(remaining: DiceAnimationVector) {
        val before = slide
        slide = remaining
        val sameDirection = remaining.x * before.x + remaining.z * before.z >= 0
        val shrinks = remaining.x * remaining.x + remaining.z * remaining.z <= before.x * before.x + before.z * before.z
        // 距離變長是開始了另一次滑動，這時牌還沒有移動。
        if (raised.value == 0.0 || !sameDirection || !shrinks) return
        x.shift(before.x - remaining.x)
        z.shift(before.z - remaining.z)
    }

    /**
     * 往目標前進一段時間。
     *
     * @param target 要停在離桌上的位置多遠的地方。null 表示回到桌上。
     * @param elapsed 離上一次多久。
     */
    fun advance(target: DiceAnimationVector?, elapsed: Duration) {
        x.advance(target?.let { it.x - slide.x } ?: 0.0, elapsed)
        y.advance(target?.y ?: 0.0, elapsed)
        z.advance(target?.let { it.z - slide.z } ?: 0.0, elapsed)
        raised.advance(if (target == null) 0.0 else 1.0, elapsed)
        if (target == null && listOf(x, y, z, raised).all { abs(it.value) < FINISHED_DISTANCE }) cut()
    }

    /** 立刻回到桌上。 */
    fun cut() {
        x.snapTo(0.0)
        y.snapTo(0.0)
        z.snapTo(0.0)
        raised.snapTo(0.0)
        slide = DiceAnimationVector.ZERO
    }

    private companion object {
        /** 移動的快慢。胡牌時在自摸那張倒下之前回到桌上。 */
        const val RATE: Double = 12.0

        /** 剩下不到這個距離時視為已回到桌上，看不出差別。 */
        const val FINISHED_DISTANCE: Double = 0.0005
    }
}
