package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

/**
 * 在持有的場地寫入內已判定的中止，見 [AbortGameUseCase.abortHeld]。
 *
 * @property adopted 中止是否已被採用。
 * @property finisher 放開寫入之後完成中止的收尾。
 */
internal class HeldAbort(val adopted: Boolean, private val finisher: suspend () -> Boolean) {
    /**
     * 完成中止的收尾：沒有採用時回報診斷，採用時清理本場。須在放開場地寫入之後呼叫一次。
     *
     * @return 本次確實提交中止時為 true。
     */
    suspend fun finish(): Boolean = finisher()
}
