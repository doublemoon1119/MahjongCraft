package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 本局在胡牌後繼續時，贏家的手牌在胡牌演出之後的擺法與公開範圍。記在贏家身上（[BuiltInPlayerComponents.WINNER_HAND]），
 * 本局有效，下一局重設。
 *
 * @property pose 立牌與摸牌位的擺法。副露照規則原本的姿態。
 * @property audience 手牌給誰看。
 * @throws IllegalArgumentException [pose] 為 [WinnerHandPose.REVEALED] 但 [audience] 不是 [WinnerHandAudience.EVERYONE]：
 *   牌面朝上平躺本來就看得到。
 */
data class WinnerHand(
    val pose: WinnerHandPose,
    val audience: WinnerHandAudience,
) {
    init {
        require(pose != WinnerHandPose.REVEALED || audience == WinnerHandAudience.EVERYONE) { "A revealed winner hand must be visible to everyone" }
    }
}
