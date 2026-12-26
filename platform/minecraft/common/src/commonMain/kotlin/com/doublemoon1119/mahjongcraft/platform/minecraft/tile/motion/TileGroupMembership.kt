package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.uuid.Uuid

/**
 * 一群牌一起移動時，每張牌跟著移動多少。
 *
 * 剛加入的牌從 0 漸漸到 1，離開的牌從當下漸漸回到 0，因此加入與離開都不會跳一下。第一次就在裡面的牌直接是 1。
 *
 * @property durationTicks 從 0 到 1 需要的 tick 數。
 */
class TileGroupMembership(private val durationTicks: Double = DEFAULT_DURATION_TICKS) {
    /** 每張牌的進度，還沒有做緩動。 */
    private val progress = mutableMapOf<Uuid, Double>()

    /** 上一次更新的時間。還沒有更新過時為 null。 */
    private var lastTime: Double? = null

    /** 還跟著移動的牌，包含正在離開的。 */
    val tileIds: Set<Uuid> get() = progress.keys

    /**
     * 更新到指定的時間。
     *
     * @param members 現在在裡面的牌。
     * @param time 世界時間，包含部分 tick。
     */
    fun update(members: Set<Uuid>, time: Double) {
        val step = lastTime?.let { (time - it).coerceAtLeast(0.0) / durationTicks }
        lastTime = time
        members.forEach { progress[it] = if (step == null) 1.0 else ((progress[it] ?: 0.0) + step).coerceAtMost(1.0) }
        if (step == null) return
        val iterator = progress.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key in members) continue
            val remaining = entry.value - step
            if (remaining <= 0.0) iterator.remove() else entry.setValue(remaining)
        }
    }

    /**
     * 一張牌跟著移動多少。
     *
     * @param tileId 牌的識別碼。
     * @return 0 為完全不跟著移動，1 為完全跟著移動。
     */
    fun weightOf(tileId: Uuid): Double = progress[tileId]?.let { it * it * (3 - 2 * it) } ?: 0.0

    /**
     * 正在離開的牌離開多久了。
     *
     * @param tileId 牌的識別碼。
     * @return tick 數。已經完全離開時為從 1 到 0 需要的 tick 數。
     */
    fun departedTicks(tileId: Uuid): Double = (1.0 - (progress[tileId] ?: 0.0)) * durationTicks

    /** 清除全部的牌，下一次更新時在裡面的牌直接是 1。 */
    fun clear() {
        progress.clear()
        lastTime = null
    }

    private companion object {
        /** 預設從 0 到 1 需要的 tick 數。 */
        const val DEFAULT_DURATION_TICKS: Double = HandDeparturePath.DURATION_TICKS
    }
}
