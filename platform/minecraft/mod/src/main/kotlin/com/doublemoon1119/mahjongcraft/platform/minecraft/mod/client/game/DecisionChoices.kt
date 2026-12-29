package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto

/**
 * 把玩家在操作面板或按鈕上的選擇送給控制器。
 *
 * @property prompt 目前權威決策提示。
 * @property isReaction 是否為回應他家動作的決策，決定跳過時提交 Pass 或進入直接出牌。
 * @property controller 接收玩家操作的控制器。
 */
internal class DecisionChoices(
    private val prompt: PlayerDecisionPromptDto,
    private val isReaction: Boolean,
    private val controller: PlayerDecisionHudController,
) {
    /** 規則選擇中代表跳過的選項。沒有時為 null。 */
    private val rulePassOptionId: String?
        get() = (prompt.ruleDecision as? RuleDecisionPromptDto.SingleChoice)?.passOptionId

    /** 這個決策是否可以跳過。 */
    val canSkip: Boolean
        get() = prompt.ruleDecision == null || rulePassOptionId != null

    /**
     * 選擇一個動作。
     *
     * @param entry 被點擊的操作卡片。
     */
    fun choose(entry: DecisionEntry) {
        when (val intent = entry.intent) {
            is DecisionEntryIntent.SubmitAction ->
                controller.submit(prompt, PlayerDecisionSelectionKindDto.ACTION, intent.token)
            is DecisionEntryIntent.BeginActionTileSelection ->
                controller.beginActionTileSelection(prompt, intent.action)
            DecisionEntryIntent.ConfirmRuleDecision ->
                controller.submit(prompt, PlayerDecisionSelectionKindDto.DECISION_CONFIRM)
            is DecisionEntryIntent.ChooseRuleDecisionOption ->
                controller.submit(prompt, PlayerDecisionSelectionKindDto.DECISION_CHOICE, intent.optionId)
            DecisionEntryIntent.BeginRuleDecisionTileSelection ->
                controller.beginRuleDecisionTileSelection(prompt)
        }
    }

    /**
     * 規則選擇的跳過提交規則指定的跳過選項。他家捨牌與搶和視窗的跳過提交正式 Pass，自己回合的跳過改為進入普通實體出牌模式。
     */
    fun skip() {
        val pass = prompt.actions.firstOrNull { it.actionId == BuiltInGameActionIds.PASS }
        val rulePass = rulePassOptionId
        if (rulePass != null) {
            controller.submit(prompt, PlayerDecisionSelectionKindDto.DECISION_CHOICE, rulePass)
        } else if (isReaction && pass != null) {
            controller.submit(prompt, PlayerDecisionSelectionKindDto.ACTION, pass.token)
        } else {
            controller.beginDirectDiscard(prompt)
        }
    }
}
