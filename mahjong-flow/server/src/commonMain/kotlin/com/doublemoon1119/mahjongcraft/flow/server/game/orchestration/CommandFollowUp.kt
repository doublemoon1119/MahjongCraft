package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

/** 命令之後的系統銜接（本局收尾、摸牌後的規則選擇、牌山摸完的處理）的結果。 */
sealed interface CommandFollowUp {
    /** 銜接已完成，或沒有需要銜接的事。 */
    data object Completed : CommandFollowUp

    /** 銜接沒有做完：對局已不是銜接開始時的局面、場地已換成另一場，或命令之後發生可隔離的故障。之後由恢復流程或下一次推進接手。 */
    data object Stopped : CommandFollowUp

    /**
     * 銜接時規則違反契約，這一場已中止。
     *
     * @property reasonId 中止原因識別碼。
     */
    data class Aborted(val reasonId: String) : CommandFollowUp
}
