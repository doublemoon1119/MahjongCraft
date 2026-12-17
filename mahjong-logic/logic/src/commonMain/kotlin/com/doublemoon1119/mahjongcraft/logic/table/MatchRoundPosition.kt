package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.Wind

/**
 * 整場對局中的權威局位。
 *
 * @property sequenceIndex 從零開始、跨場風遞增的穩定賽程序號，小於 [TableState.MAX_ROUND_COUNT]，讓 [roundNumber] 不會超出整數範圍。
 * @property prevalentWind 此局場風。
 * @property localRoundNumber 此場風內從一開始的局數。
 * @property phase 此局屬於原定賽程或延長賽。
 */
data class MatchRoundPosition(
    val sequenceIndex: Int,
    val prevalentWind: Wind,
    val localRoundNumber: Int,
    val phase: MatchRoundPhase = MatchRoundPhase.REGULAR,
) {
    init {
        require(sequenceIndex in 0 until TableState.MAX_ROUND_COUNT) { "Match round sequenceIndex must be between 0 and ${TableState.MAX_ROUND_COUNT - 1}" }
        require(localRoundNumber > 0) { "Match round localRoundNumber must be positive" }
    }

    /** 供既有事件與呈現使用、從一開始的絕對局數。 */
    val roundNumber: Int get() = sequenceIndex + 1

    companion object {
        /** 一般麻將對局的預設初始局位。 */
        fun initial(): MatchRoundPosition = MatchRoundPosition(0, Wind.EAST, 1)
    }
}
