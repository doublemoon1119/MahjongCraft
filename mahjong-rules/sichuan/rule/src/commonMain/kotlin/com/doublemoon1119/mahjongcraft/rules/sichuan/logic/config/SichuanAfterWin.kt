package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

/** 有人和牌之後，這一局怎麼繼續。 */
enum class SichuanAfterWin {
    /** 和牌的人離場，其他人繼續打，直到只剩一人或牌摸完。 */
    BLOOD_BATTLE,

    /** 和牌的人留在牌局裡繼續摸打，可以再和，直到牌摸完。 */
    BLOOD_FLOW,

    /** 第一個人和牌時這一局就結束。一炮多響時同一張牌的和牌者都算。 */
    ROUND_ENDS,
}
