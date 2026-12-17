package com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0

/** 終局名次的宣告式揭曉方向。 */
enum class MatchSettlementRevealOrder {
    /** 從末位依序揭曉至第一名。 */
    LAST_TO_FIRST,

    /** 從第一名依序揭曉至末位。 */
    FIRST_TO_LAST,
}
