package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

/**
 * 無法只從手牌看出、需由對局流程確認的和牌情境。
 *
 * @property isLastWallTile 和牌張是否為牌牆最後一張牌，或在最後一張牌摸走後打出的牌。
 * @property isReplacementWin 是否以開槓後直接補進的牌自摸。補進花牌後再補的牌不算。
 * @property isRobbingKong 是否和別人加槓的牌。
 * @property isLastOfItsKind 和牌前，同一種牌的另外三張是否已經亮在桌面上。
 */
data class GuobiaoWinSituation(
    val isLastWallTile: Boolean = false,
    val isReplacementWin: Boolean = false,
    val isRobbingKong: Boolean = false,
    val isLastOfItsKind: Boolean = false,
)
