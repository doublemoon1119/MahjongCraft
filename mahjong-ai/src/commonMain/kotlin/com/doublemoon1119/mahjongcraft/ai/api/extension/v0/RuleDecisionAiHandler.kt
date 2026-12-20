package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 規則專屬的 AI 規則選擇方式，例如四川麻將挑選要換出的三張與定缺的花色。
 *
 * - 只能使用 [RuleDecisionAiContext] 裡這位 AI 看得到的資訊。
 * - 登記後同一個實例供所有對局共用，不同對局可能同時呼叫 [decide]。每次選擇的中間結果放在區域變數或每次新建的物件裡。
 * - 在 AI 專用的執行環境中呼叫，超過等待上限或丟出例外時，改用規則為逾時準備的預設提交。
 */
fun interface RuleDecisionAiHandler {
    /**
     * 依 [context] 決定提交內容，不直接套用。
     *
     * @param context 本次選擇步驟的可見資訊與可提交選項。
     * @param module 本局使用的規則模組。
     * @return 要提交的內容。不處理這個步驟時為 null，改用預設提交（[RuleDecisionAiContext.defaultSubmission]）。
     */
    fun decide(context: RuleDecisionAiContext, module: MahjongRuleModule<*>): RuleDecisionSubmission?
}
