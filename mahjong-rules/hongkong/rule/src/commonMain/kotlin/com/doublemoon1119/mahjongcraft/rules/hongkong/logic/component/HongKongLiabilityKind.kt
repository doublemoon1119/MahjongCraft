package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

/** 包牌成立的原因。 */
enum class HongKongLiabilityKind {
    /** 十二章包：打出的牌讓對手完成第四組明章。 */
    TWELVE_TILES,

    /** 大三元包：打出的牌讓對手碰或槓成第三副三元牌。 */
    BIG_THREE_DRAGONS,
}
