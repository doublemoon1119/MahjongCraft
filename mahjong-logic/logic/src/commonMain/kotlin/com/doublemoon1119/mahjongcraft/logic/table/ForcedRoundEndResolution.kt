package com.doublemoon1119.mahjongcraft.logic.table

/** 規則把強制結束本局的參數換算後的結果。 */
sealed interface ForcedRoundEndResolution {
    /**
     * 接受這組參數。
     *
     * @property transitionDirective 下一任莊家。指定的玩家必須在本桌，而且不是現任莊家。
     * @property nextComboCount 寫明的下一局連莊次數（例如日麻的本場數），從 `0` 到 [TableState.MAX_COMBO_COUNT]。
     * 沒有寫明時為 null，由規則的換局政策照常計算。
     */
    data class Accepted(
        val transitionDirective: RoundTransitionDirective,
        val nextComboCount: Int?,
    ) : ForcedRoundEndResolution {
        init {
            require(nextComboCount == null || nextComboCount in 0..TableState.MAX_COMBO_COUNT) {
                "Forced round end combo count must be between 0 and ${TableState.MAX_COMBO_COUNT}"
            }
        }
    }

    /**
     * 拒絕這組參數，對局不變。
     *
     * @property diagnostic 給下指令的人看的說明。
     */
    data class Rejected(val diagnostic: String) : ForcedRoundEndResolution
}
