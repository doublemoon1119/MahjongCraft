package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

/**
 * 和牌當下由桌況判斷的情境。
 *
 * @property isWinAfterKan 是否為槓後補摸的牌自摸。
 * @property isWinOnKanDiscard 是否和別人槓後打出的牌。
 * @property isRobbingKan 是否搶別人加槓的牌。
 * @property isLastTile 是否為牌牆摸完後的最後一張牌。
 * @property openingWin 天胡或地胡。其他時候為 null。
 */
data class SichuanWinSituation(
    val isWinAfterKan: Boolean = false,
    val isWinOnKanDiscard: Boolean = false,
    val isRobbingKan: Boolean = false,
    val isLastTile: Boolean = false,
    val openingWin: SichuanFanType? = null,
) {
    init {
        require(openingWin == null || openingWin == SichuanFanType.HEAVENLY_WIN || openingWin == SichuanFanType.EARTHLY_WIN) {
            "Opening win must be heavenly or earthly"
        }
    }
}
