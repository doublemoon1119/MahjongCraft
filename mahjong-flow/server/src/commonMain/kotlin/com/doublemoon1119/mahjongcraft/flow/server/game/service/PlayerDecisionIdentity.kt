package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import kotlin.uuid.Uuid

/**
 * 對局正在等一位玩家做的那一個決策。同一個決策期間不變；決策換掉、換局或換場之後不同。
 *
 * - 自己回合以對局的決策修訂（[Game.decisionRevision]）區分。改變決策依據的寫入都會推進修訂，例如桌況、規則選擇、待完成流程、
 *   強制自動操作名單或 AI 策略的改變；只有計時或立牌排列順序改變時不推進。
 * - 回應他家打牌或搶和時，以那一次回應機會區分。其他玩家先回應不改變；這位玩家已回應之後就不再是他的決策。
 * - 規則選擇以選擇視窗區分。其他參與者先提交不改變；同一個規則的下一步是新的視窗。
 *
 * @property matchId 場次。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property phase 決策種類。
 * @property occasionId 回應機會或規則選擇視窗的識別碼。自己回合為 null。
 * @property ownTurnRevision 自己回合時的決策修訂。其他決策為 null。
 */
data class PlayerDecisionIdentity(
    val matchId: Uuid,
    val roundSerial: Int,
    val openingGeneration: Long,
    val phase: PlayerDecisionPhase,
    val occasionId: Uuid?,
    val ownTurnRevision: Long?,
)

/**
 * 這場對局目前正在等 [playerId] 做的決策。只讀 [Game] 本身，不讀寫其他狀態，也不掛起。
 *
 * - 對局已結束，或正在等待續打的和牌呈現時，沒有在等任何人。
 * - 規則選擇開著時，只在等還沒提交的參與者做這個規則選擇，不看底下的桌況。
 * - 沒有規則選擇而掛著待完成流程時，沒有在等任何人。
 * - 其他時候依桌況判斷是否輪到他打牌或回應別人的牌。
 *
 * @param playerId 要查詢的玩家。
 * @param actionContexts 依桌況解析操作權的解析器。
 * @return 正在等待的決策。沒有在等這位玩家時為 null。
 */
fun Game.playerDecisionIdentity(playerId: Uuid, actionContexts: PlayerActionContextResolver): PlayerDecisionIdentity? {
    if (isMatchOver || pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return null
    val ruleDecision = pendingRuleDecision
    if (ruleDecision != null) {
        if (playerId !in ruleDecision.participantPlayerIds || playerId in ruleDecision.completedPlayerIds) return null
        val phase = when (ruleDecision.step.timeSource) {
            RuleDecisionTimeSource.RULE_DECISION_TIME -> PlayerDecisionPhase.RULE_DECISION
            RuleDecisionTimeSource.ACTION_TIME -> PlayerDecisionPhase.RULE_ACTION
        }
        return identity(phase = phase, occasionId = ruleDecision.id, ownTurnRevision = null)
    }
    if (pendingTransition != null) return null
    return when (val context = actionContexts.resolveFor(tableState, playerId)) {
        null -> null
        is PlayerActionContext.RobbingReaction -> identity(phase = context.phase, occasionId = context.pending.id, ownTurnRevision = null)
        is PlayerActionContext.DiscardReaction -> identity(phase = context.phase, occasionId = context.pending.id, ownTurnRevision = null)
        is PlayerActionContext.OwnTurn -> identity(phase = context.phase, occasionId = null, ownTurnRevision = decisionRevision)
    }
}

/**
 * 以這場對局的場次、局序與開局世代組成決策身分。
 *
 * @param phase 決策種類。
 * @param occasionId 回應機會或規則選擇視窗。
 * @param ownTurnRevision 自己回合時的決策修訂。
 * @return 決策身分。
 */
private fun Game.identity(phase: PlayerDecisionPhase, occasionId: Uuid?, ownTurnRevision: Long?): PlayerDecisionIdentity = PlayerDecisionIdentity(
    matchId = matchId,
    roundSerial = tableState.roundSerial,
    openingGeneration = openingGeneration,
    phase = phase,
    occasionId = occasionId,
    ownTurnRevision = ownTurnRevision,
)
