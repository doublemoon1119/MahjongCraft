package com.doublemoon1119.mahjongcraft.logic.table

/** 本局在胡牌後繼續時，贏家的手牌給誰看。 */
enum class WinnerHandAudience {
    /** 所有人，包含旁觀者與公共讀取。 */
    EVERYONE,

    /** 只有贏家自己。旁觀者照房間的旁觀設定。 */
    OWNER,
}
