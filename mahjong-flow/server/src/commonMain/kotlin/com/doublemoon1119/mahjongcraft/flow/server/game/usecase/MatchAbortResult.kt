package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

/** [AbortGameUseCase.abortMatch] 的結果。 */
enum class MatchAbortResult {
    /** 已中止，場地回到房間。 */
    ABORTED,

    /** 這一場已經結束，正在等回到房間，沒有中止。 */
    MATCH_OVER,

    /** 場地沒有對局或是別的場次，沒有中止。 */
    NOT_AT_VENUE,
}
