package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

/** 強制結束本局的結果。 */
sealed interface ForcedRoundEndResult {
    /** 本局已強制結束，結算呈現已排入。 */
    data object Ended : ForcedRoundEndResult

    /**
     * 沒有結束本局，對局不變。
     *
     * @property diagnostic 給下指令的人看的英文說明。
     */
    data class Rejected(val diagnostic: String) : ForcedRoundEndResult

    /**
     * 規則的程式碼失敗，或規則換算出不合法的結果，沒有結束本局，對局不變。
     *
     * @property diagnostic 給下指令的人看的英文說明。
     * @property failure 規則丟出的失敗。換算結果不合法時為 null。
     */
    data class RuleFailed(val diagnostic: String, val failure: Throwable?) : ForcedRoundEndResult
}
