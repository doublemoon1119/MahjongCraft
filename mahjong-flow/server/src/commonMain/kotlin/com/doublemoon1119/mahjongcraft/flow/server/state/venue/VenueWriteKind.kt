package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition

/** 一筆交易在一個場地上的寫入種類，由寫入方明確標記，不從前後的對局推斷。 */
enum class VenueWriteKind {
    /** 一般寫入。 */
    REGULAR,

    /** 只記錄命令發現的牌山已摸完：掛上 [PendingGameTransition.ResolveExhaustedWall]，不採用命令的決策。 */
    EXHAUSTED_WALL,
}
