package com.doublemoon1119.mahjongcraft.platform.minecraft.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import kotlinx.serialization.Serializable

/** 將流程決策階段轉成網路 DTO。 */
fun PlayerDecisionPhase.toDto(): PlayerDecisionPhaseDto = when (this) {
    PlayerDecisionPhase.RULE_DECISION -> PlayerDecisionPhaseDto.RULE_DECISION
    PlayerDecisionPhase.RULE_ACTION -> PlayerDecisionPhaseDto.RULE_ACTION
    PlayerDecisionPhase.OWN_TURN -> PlayerDecisionPhaseDto.OWN_TURN
    PlayerDecisionPhase.DISCARD_REACTION -> PlayerDecisionPhaseDto.DISCARD_REACTION
    PlayerDecisionPhase.ROBBING_REACTION -> PlayerDecisionPhaseDto.ROBBING_REACTION
}

/** 將網路決策階段還原成 flow common 型別。 */
fun PlayerDecisionPhaseDto.toDomain(): PlayerDecisionPhase = when (this) {
    PlayerDecisionPhaseDto.RULE_DECISION -> PlayerDecisionPhase.RULE_DECISION
    PlayerDecisionPhaseDto.RULE_ACTION -> PlayerDecisionPhase.RULE_ACTION
    PlayerDecisionPhaseDto.OWN_TURN -> PlayerDecisionPhase.OWN_TURN
    PlayerDecisionPhaseDto.DISCARD_REACTION -> PlayerDecisionPhase.DISCARD_REACTION
    PlayerDecisionPhaseDto.ROBBING_REACTION -> PlayerDecisionPhase.ROBBING_REACTION
}

/**
 * `mahjongcraft:decision_preview` S2C 頻道的開發預覽 payload：不經對局，直接在客戶端顯示固定的決策提示。
 *
 * 預覽不屬於任何同步輪次，客戶端開始新的輪次時一併清除。
 *
 * @property previewId 預覽的識別碼，客戶端當作場地存放。
 * @property status 要顯示的提示與倒數。`null` 表示結束預覽。
 */
@Serializable
data class DecisionPreviewPayloadDto(
    val previewId: String,
    val status: DecisionTimerStatusDto?,
)
