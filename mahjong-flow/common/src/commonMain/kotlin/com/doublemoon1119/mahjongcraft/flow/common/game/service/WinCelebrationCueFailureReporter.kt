package com.doublemoon1119.mahjongcraft.flow.common.game.service

/** 回報規則的和牌展示理由解析失敗。失敗已隔離，和牌照常演出，只是不帶展示理由。 */
fun interface WinCelebrationCueFailureReporter {
    /**
     * 回報一次展示理由解析失敗。
     *
     * @param ruleModuleId 解析器所屬規則。
     * @param cause 解析或複製回傳清單時的失敗原因。
     */
    fun cuesFailed(ruleModuleId: String, cause: Throwable)

    /** [NONE] 所在的伴生物件。 */
    companion object {
        /** 不記錄失敗的回報器。 */
        val NONE: WinCelebrationCueFailureReporter = WinCelebrationCueFailureReporter { _, _ -> }
    }
}
