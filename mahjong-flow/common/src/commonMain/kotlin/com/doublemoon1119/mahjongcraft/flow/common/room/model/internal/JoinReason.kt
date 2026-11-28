package com.doublemoon1119.mahjongcraft.flow.common.room.model.internal

/**
 * 定義玩家加入房間的原因。
 */
sealed interface JoinReason {
    /** 房主創建房間。 */
    data object Created : JoinReason

    /** 玩家主動加入房間。 */
    data object Joined : JoinReason

    /** 對局結束，玩家回到房間。 */
    data object MatchEnded : JoinReason

    /** 本場提前中止，玩家返回仍可操作的房間。 */
    data object MatchAborted : JoinReason
}
