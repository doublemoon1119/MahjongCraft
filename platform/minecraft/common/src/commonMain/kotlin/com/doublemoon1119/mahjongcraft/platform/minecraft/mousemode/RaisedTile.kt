package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/**
 * 點兩下打出時，第一下選中而升起的牌。升起與放下都是連續的動作。
 *
 * @property duration 從原位到完全升起的時間。
 */
class RaisedTile(private val duration: Duration = DEFAULT_DURATION) {
    /**
     * 一張牌的升降。
     *
     * @property from 開始時的高度，0 為原位，1 為完全升起。
     * @property since 開始的時間。
     */
    private class Move(val from: Float, val since: Duration)

    /** 正在升降或停在升起位置的牌。 */
    private val moves = mutableMapOf<Uuid, Move>()

    /** 目前選中的牌。沒有選中時為 null。 */
    var tileId: Uuid? = null
        private set

    /**
     * 改選一張牌，原本的牌放下。
     *
     * @param tileId 要選中的牌。null 為全部放下。
     * @param now 目前的時間。
     */
    fun select(tileId: Uuid?, now: Duration) {
        if (tileId == this.tileId) return
        val heights = heights(now)
        listOfNotNull(this.tileId, tileId).forEach { moves[it] = Move(from = heights[it] ?: 0.0f, since = now) }
        this.tileId = tileId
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
            (if (id == tileId) move.from + change else move.from - change).coerceIn(0.0f, 1.0f)
        }
        moves.keys.removeAll { it != tileId && result[it] == 0.0f }
        return result.filterValues { it > 0.0f }
    }

    private companion object {
        /** 預設的升起時間。 */
        val DEFAULT_DURATION: Duration = 120.milliseconds
    }
}
