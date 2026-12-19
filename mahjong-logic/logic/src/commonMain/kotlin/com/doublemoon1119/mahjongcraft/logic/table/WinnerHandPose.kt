package com.doublemoon1119.mahjongcraft.logic.table

/** 本局在胡牌後繼續時，贏家的立牌與摸牌位在胡牌演出之後的擺法。 */
enum class WinnerHandPose {
    /** 蓋起來：牌背朝上平躺。 */
    CONCEALED,

    /** 照常立著。 */
    STANDING,

    /** 維持攤開：牌面朝上平躺，之後摸進來的牌也是平攤的姿態。 */
    REVEALED,
}
