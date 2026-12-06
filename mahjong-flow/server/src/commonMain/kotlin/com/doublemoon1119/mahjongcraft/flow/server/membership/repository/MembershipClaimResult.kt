package com.doublemoon1119.mahjongcraft.flow.server.membership.repository

/** 有條件占用場地的結果。 */
enum class MembershipClaimResult {
    /** 玩家已占用這個場地，包含原本就占用同一場地。 */
    CLAIMED,

    /** 玩家已占用其他場地，歸屬不變。 */
    HELD_ELSEWHERE,

    /** 玩家已不屬於這個場地，歸屬不變。 */
    STALE,
}
