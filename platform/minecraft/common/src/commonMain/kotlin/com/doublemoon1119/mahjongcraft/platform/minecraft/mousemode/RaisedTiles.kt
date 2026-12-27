package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/**
 * 選中而升起的手牌，例如點兩下打出時第一下選中的牌。升起與放下都是連續的動作。
 *
 * @property duration 從原位到完全升起的時間。
 */
class RaisedTiles(private val duration: Duration = DEFAULT_DURATION) {
    /**
     * 一張牌的升降。
     *
     * @property from 開始時的高度，0 為原位，1 為完全升起。
     * @property since 開始的時間。
     */
    private class Move(val from: Float, val since: Duration)

    /** 正在升降或停在升起位置的牌。 */
    private val moves = mutableMapOf<Uuid, Move>()

    /** 目前選中的牌。沒有選中時為空集合。 */
    var tileIds: Set<Uuid> = emptySet()
        private set

    /**
     * 改選另一些牌，不再選中的牌放下。
     *
     * @param tileIds 要選中的牌。空集合為全部放下。
     * @param now 目前的時間。
     */
    fun select(tileIds: Set<Uuid>, now: Duration) {
        if (tileIds == this.tileIds) return
        val heights = heights(now)
        // 前後都選中的牌維持原本的動作。
        ((this.tileIds - tileIds) + (tileIds - this.tileIds)).forEach { moves[it] = Move(from = heights[it] ?: 0.0f, since = now) }
        this.tileIds = tileIds
    }

    /**
     * 各張牌這一刻的高度。
     *
     * @param now 目前的時間。
     * @return 不在原位的牌與它的高度，0 為原位，1 為完全升起。
     */
    fun heights(now: Duration): Map<Uuid, Float> {
        val result = moves.mapValues { (id, move) ->
            val change = ((now - move.since) / duration).toFloat()
            (if (id in tileIds) move.from + change else move.from - change).coerceIn(0.0f, 1.0f)
        }
        moves.keys.removeAll { it !in tileIds && result[it] == 0.0f }
        return result.filterValues { it > 0.0f }
    }

    private companion object {
        /** 預設的升起時間。 */
        val DEFAULT_DURATION: Duration = 120.milliseconds
    }
}
