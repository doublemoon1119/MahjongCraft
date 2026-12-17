package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameCommandResult

/** 回覆給送出決策的玩家的提交結果，見 [GameCommandResult.submissionOutcome]。 */
enum class DecisionSubmissionOutcome {
    /** 對局已接受這次提交。 */
    ACCEPTED,

    /** 送出時看到的那一場或那個決策已被取代，提交沒有生效。 */
    STALE,

    /** 提交被拒絕。 */
    REJECTED,
}
