package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

/** 等一場對局封存進牌譜時，某一次查詢的結果。 */
internal sealed interface AutotestArchiveOutcome {
    /** 已有完整 Replay。 */
    data object Archived : AutotestArchiveOutcome

    /** 還沒封存，之後仍可能封存，例如事件還在寫或另一項牌譜管理工作進行中。 */
    data object Pending : AutotestArchiveOutcome

    /**
     * 不會再封存，例如已被清理、有遺失的事件、記錄沒有完成，或場次已結束卻沒有 Replay。
     *
     * @property reason 原因。
     */
    data class Failed(val reason: String) : AutotestArchiveOutcome
}
