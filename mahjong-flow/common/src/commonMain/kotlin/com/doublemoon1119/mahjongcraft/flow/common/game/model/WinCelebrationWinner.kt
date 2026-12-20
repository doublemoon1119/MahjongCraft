package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 批次胡牌展示中的單一贏家。
 *
 * @property seatIndex 贏家座位。
 * @property cueIds 這次和牌值得額外展示的理由 ID，依規則決定的順序排列（例如日麻的自然役滿，倍數高者在前）。
 * 沒有時為空清單。要展示哪一個、怎麼展示由平台決定。
 */
data class WinCelebrationWinner(val seatIndex: Int, val cueIds: List<String> = emptyList()) {
    /** [requireValidCueIds] 所在的伴生物件。 */
    companion object {
        /**
         * 要求一位贏家的展示理由 ID 格式正確。不檢查是否有對應的展示，沒有展示的理由只是不播放。
         *
         * @param cueIds 規則給這位贏家的展示理由 ID。
         * @throws IllegalArgumentException 有 ID 不是 `namespace:path` 格式，或有重複的 ID。
         */
        fun requireValidCueIds(cueIds: List<String>) {
            cueIds.forEach { cueId -> NamespacedId.requireValid(cueId) { "Celebration cue ID must be namespaced: $cueId" } }
            require(cueIds.size == cueIds.toSet().size) { "Celebration cue IDs must not repeat: $cueIds" }
        }
    }
}
