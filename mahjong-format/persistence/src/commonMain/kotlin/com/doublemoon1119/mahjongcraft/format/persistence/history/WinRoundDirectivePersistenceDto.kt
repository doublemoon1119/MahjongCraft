package com.doublemoon1119.mahjongcraft.format.persistence.history

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 胡牌後續決策的明確持久化表示。 */
@Serializable
@SerialName("win_round_directive")
sealed interface WinRoundDirectivePersistenceDto {
    /** 結束目前這一局。 */
    @Serializable
    @SerialName("end_round")
    data object EndRound : WinRoundDirectivePersistenceDto

    /**
     * 依指定結算模式繼續本局，並交由下一位玩家行動。
     *
     * @property newlyFinishedPlayerIds 因本次結算而完成的玩家 UUID 字串。
     * @property nextPlayerId 下一個行動玩家的 UUID 字串。
     * @property settlementDetail 結算模式的列舉名稱。
     * @property revealsWinnerHands 胡牌當下是否倒下贏家的手牌。
     * @property winnerHandPose 演出之後贏家手牌擺法的列舉名稱。
     * @property winnerHandAudience 演出之後贏家手牌公開範圍的列舉名稱。
     */
    @Serializable
    @SerialName(CONTINUE_ROUND_TYPE)
    data class ContinueRound(
        val newlyFinishedPlayerIds: Set<String>,
        val nextPlayerId: String,
        val settlementDetail: String,
        val revealsWinnerHands: Boolean,
        val winnerHandPose: String,
        val winnerHandAudience: String,
    ) : WinRoundDirectivePersistenceDto

    companion object {
        /** 本局繼續的種類識別碼。 */
        const val CONTINUE_ROUND_TYPE = "continue_round"
    }
}
