package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.world.entity.Entity

/**
 * 伺服器啟動、client 端依開始時間插值的移動動畫的同步欄位：是否播放中、開始時間、長度、拋物線高度與起點偏移。
 *
 * - 實體本身固定在動畫終點，render 依這些欄位算出動畫途中的位置。
 * - 每個實體類別在 companion 中各建立一份，欄位以該類別登記；建立的位置決定這些欄位在該類別同步資料中的順序。
 *
 * @param entityClass 擁有這些欄位的實體類別。
 */
internal class SyncedMotionAnimation(entityClass: Class<out Entity>) {
    /** 是否正在播放動畫。 */
    private val animating: EntityDataAccessor<Boolean> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.BOOLEAN)

    /** 動畫開始的 server game time。 */
    private val startGameTime: EntityDataAccessor<Long> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.LONG)

    /** 動畫總長度（ticks）。 */
    private val durationTicks: EntityDataAccessor<Int> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.INT)

    /** 動畫拋物線最高額外高度。 */
    private val arcHeight: EntityDataAccessor<Float> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.FLOAT)

    /** 動畫起點相對終點的 X 偏移。 */
    private val startOffsetX: EntityDataAccessor<Float> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.FLOAT)

    /** 動畫起點相對終點的 Y 偏移。 */
    private val startOffsetY: EntityDataAccessor<Float> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.FLOAT)

    /** 動畫起點相對終點的 Z 偏移。 */
    private val startOffsetZ: EntityDataAccessor<Float> = SynchedEntityData.defineId(entityClass, EntityDataSerializers.FLOAT)

    /**
     * 宣告這些欄位與初始值：沒有播放動畫、長度 1 tick、沒有拋物線與偏移。
     *
     * @param data 實體的同步資料宣告。
     */
    fun define(data: SyncedDataDefiner) {
        data.define(animating, false)
        data.define(startGameTime, 0L)
        data.define(durationTicks, 1)
        data.define(arcHeight, 0.0f)
        data.define(startOffsetX, 0.0f)
        data.define(startOffsetY, 0.0f)
        data.define(startOffsetZ, 0.0f)
    }

    /**
     * 寫入動畫的開始時間、長度、拋物線高度與起點偏移。是否播放中由呼叫端另外以 [setAnimating] 設定。
     *
     * @param data 實體的同步資料。
     * @param step 已排程的移動動畫。
     * @param startGameTime 動畫的絕對開始遊戲時間。
     */
    fun start(data: SynchedEntityData, step: AnimationStep.PlayMotion, startGameTime: Long) {
        data.set(this.startGameTime, startGameTime)
        data.set(durationTicks, step.durationTicks)
        data.set(arcHeight, step.arcHeight.toFloat())
        data.set(startOffsetX, step.startOffsetX.toFloat())
        data.set(startOffsetY, step.startOffsetY.toFloat())
        data.set(startOffsetZ, step.startOffsetZ.toFloat())
    }

    /**
     * 設定是否正在播放動畫。
     *
     * @param data 實體的同步資料。
     * @param value 是否正在播放。
     */
    fun setAnimating(data: SynchedEntityData, value: Boolean) = data.set(animating, value)

    /**
     * @param data 實體的同步資料。
     * @return 是否正在播放動畫。
     */
    fun isAnimating(data: SynchedEntityData): Boolean = data.get(animating)

    /**
     * @param data 實體的同步資料。
     * @return 動畫開始的 server game time。
     */
    fun startGameTime(data: SynchedEntityData): Long = data.get(startGameTime)

    /**
     * @param data 實體的同步資料。
     * @return 動畫總長度，以 server ticks 表示。
     */
    fun durationTicks(data: SynchedEntityData): Int = data.get(durationTicks)

    /**
     * @param data 實體的同步資料。
     * @return 拋物線最高額外高度。
     */
    fun arcHeight(data: SynchedEntityData): Double = data.get(arcHeight).toDouble()

    /**
     * @param data 實體的同步資料。
     * @return 動畫起點相對實體最終位置的向量。
     */
    fun startOffset(data: SynchedEntityData): DiceAnimationVector = DiceAnimationVector(
        x = data.get(startOffsetX).toDouble(),
        y = data.get(startOffsetY).toDouble(),
        z = data.get(startOffsetZ).toDouble(),
    )
}
