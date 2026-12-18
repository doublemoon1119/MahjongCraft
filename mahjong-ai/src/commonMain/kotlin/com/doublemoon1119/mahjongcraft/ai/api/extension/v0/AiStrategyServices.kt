package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot

/**
 * 平台提供給 AI 策略的執行期服務。內建策略與第三方策略使用同一組服務。
 *
 * - 建立策略時由 [MahjongAiStrategyDefinition.factory] 收到，策略可以保留它供之後每次決策使用。
 * - 所有方法都可能被不同對局同時呼叫，實作可跨執行緒使用。
 * - 服務轉交給規則登記的模組工廠、轉換方式、對手模型工廠與規則選擇方式，它們同樣會被同時呼叫，見 [MahjongModuleDefinition]、
 *   [ExtensionGameActionAiHandler]、[OpponentModelDefinition] 與 [RuleDecisionAiHandler]。
 */
interface AiStrategyServices {
    /**
     * 取得桌況所屬對局使用的規則模組，例如用來計算向聽、解讀牌面或查詢規則的打點估計。
     *
     * @param snapshot 決策情境中的桌況快照。
     * @return 對局設定對應的規則模組。
     * @throws IllegalStateException 對局設定對應的規則沒有登記時拋出，與規則登記表的契約相同。
     */
    fun ruleModule(snapshot: TableStateSnapshot): MahjongRuleModule<*>

    /**
     * 把規則的擴充動作轉成可提交的命令候選，例如日麻的立直要另外選出宣告時打出的牌。
     *
     * @param action [AiDecisionContext.legalActions] 中的擴充動作。
     * @param context 本次決策的情境。
     * @return 規則登記的轉換方式產生的命令候選。沒有登記這種動作的轉換方式時為空清單。
     * @throws IllegalStateException 登記了這種動作的轉換方式，但 [context] 的對局設定對應的規則沒有登記時拋出，
     *   和 [ruleModule] 相同。轉換方式需要規則模組，所以會先查規則，再交給轉換方式。
     */
    fun extensionCommandCandidates(action: ExtensionGameAction, context: AiDecisionContext): List<ExtensionCommandCandidate>

    /**
     * 建立規則登記的對手模型，用來估計各家的聽牌可能性與危險牌。
     *
     * @param module 本局使用的規則模組。
     * @param depth 推測對手手牌的深度。
     * @return 對手模型。規則沒有登記時使用不依賴特定規則的模型。
     */
    fun opponentModel(module: MahjongRuleModule<*>, depth: ReadingDepth): OpponentModel

    /**
     * 以規則登記的選擇方式決定規則選擇步驟的提交，例如四川麻將要換出的三張。
     *
     * @param context 本次選擇步驟的可見資訊與可提交選項。
     * @return 規則登記的選擇方式的提交。規則沒有登記，或選擇方式不處理這個步驟時，為預設提交（[RuleDecisionAiContext.defaultSubmission]）。
     * @throws IllegalStateException [context] 的對局設定對應的規則沒有登記時拋出，和 [ruleModule] 相同。
     */
    fun ruleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission
}
