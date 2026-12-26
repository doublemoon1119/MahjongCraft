package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

/**
 * 無法只從手牌看出、需由對局流程確認的食糊情境。
 *
 * @property isLastWallTile 自摸的牌是否為牌牆最後一張牌，包含補進的牌。
 * @property consecutiveKongs 自摸的牌是開槓後直接補進的牌時，到這次為止連續開了幾次槓。其他情況為 0，補過花就重新計算。
 * @property isRobbingKong 是否食別人用來開槓的牌。
 * @property isOpeningWin 莊家是否以起手的牌自摸，或閒家是否以起手的牌食莊家打出的第一張牌。莊家開過槓時為 false。
 */
data class HongKongWinSituation(
    val isLastWallTile: Boolean = false,
    val consecutiveKongs: Int = 0,
    val isRobbingKong: Boolean = false,
    val isOpeningWin: Boolean = false,
) {
    init {
        require(consecutiveKongs >= 0) { "Consecutive kong count must not be negative" }
    }
}
