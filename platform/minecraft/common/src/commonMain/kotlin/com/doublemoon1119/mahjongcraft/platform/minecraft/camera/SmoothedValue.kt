package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.exp
import kotlin.time.Duration
import kotlin.time.DurationUnit

/**
 * 平滑靠近目標的數值。起步與停下都是漸進的，不會衝過頭。
 *
 * 目標中途改變時，從當下的數值與速度繼續，因此不會停頓或跳動。結果與每次前進多久無關，幀率不同時走的路線相同。
 *
 * @property rate 靠近的快慢，每秒。數字越大越快，大約 6 除以這個數字的秒數後走完全程的 98%。
 * @param initial 起始數值。
 */
internal class SmoothedValue(private val rate: Double, initial: Double = 0.0) {
    /** 目前的數值。 */
    var value: Double = initial
        private set

    /** 目前每秒的變化量。 */
    private var velocity: Double = 0.0

    /**
     * 直接換成新的數值並停住。
     *
     * @param newValue 新的數值。
     */
    fun snapTo(newValue: Double) {
        value = newValue
        velocity = 0.0
    }

    /**
     * 整個移動一段距離，速度不變。
     *
     * @param distance 移動的距離。
     */
    fun shift(distance: Double) {
        value += distance
    }

    /**
     * 往目標前進一段時間。
     *
     * @param target 目標數值。
     * @param elapsed 經過的時間。
     */
    fun advance(target: Double, elapsed: Duration) {
        val seconds = elapsed.toDouble(DurationUnit.SECONDS).coerceAtLeast(0.0)
        val offset = value - target
        val drift = velocity + rate * offset
        val decay = exp(-rate * seconds)
        value = target + (offset + drift * seconds) * decay
        velocity = (velocity - rate * drift * seconds) * decay
    }
}
