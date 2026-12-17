package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import kotlin.uuid.Uuid

/**
 * [RuleDecisionAiDriver.capture] 備齊的一次規則選擇提交。只持有擷取時的資料與固定引用，驗證提交不需要再讀權威狀態。
 *
 * @property playerId 提交的參與者。
 * @property basis 提交內容所依據的權威遊戲。
 * @property ruleDecision 擷取時的規則選擇。
 * @property module 對局的規則模組。
 * @property resolver 規則的選擇解析器。
 * @property input 參與者的輸入規格。
 * @property fallback 規則提供的預設提交。
 */
data class RuleDecisionRequest(
    val playerId: Uuid,
    val basis: Game,
    val ruleDecision: PendingRuleDecision,
    val module: MahjongRuleModule<*>,
    val resolver: RuleDecisionResolver,
    val input: RuleDecisionInputSpec,
    val fallback: RuleDecisionSubmission,
)
