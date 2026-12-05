package com.doublemoon1119.mahjongcraft.flow.server.game.service

/** 中止沒有被採用的原因。依列出的順序判定，取第一個成立的原因。 */
enum class AbortNotAdoptedReason {
    /** 場地上已經沒有對局。 */
    REMOVED,

    /** 場地上已換成另一場，或同一場已進入另一局。 */
    REPLACED,

    /** 這一場已經正常結束。 */
    MATCH_OVER,

    /** 同一局在中止依據之後已有其他寫入。 */
    SUPERSEDED,
}
