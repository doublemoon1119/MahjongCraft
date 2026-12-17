package com.doublemoon1119.mahjongcraft.flow.api.event.v0

/** 和牌方式的規則中立分類。 */
enum class WinMethod {
    /** 玩家自己摸到和牌。 */
    SELF_DRAW,

    /** 玩家胡別人的牌，例如別人打出的牌或加槓的牌。 */
    DISCARD,

    /** 規則沒有提供足夠公開資訊判斷方式。 */
    UNKNOWN,
}
