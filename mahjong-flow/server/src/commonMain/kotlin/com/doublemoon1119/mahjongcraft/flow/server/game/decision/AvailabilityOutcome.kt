package com.doublemoon1119.mahjongcraft.flow.server.game.decision

/** [GameDecisionAvailabilityService.reconcileOrExpire] 的結果。 */
enum class AvailabilityOutcome {
    /** 場地可以接受或自動推進遊戲操作。 */
    AVAILABLE,

    /** 呈現忙碌或所有真人離線，這時不推進。 */
    UNAVAILABLE,

    /** 對局因離線暫停逾時而中止。 */
    ABORTED,
}
