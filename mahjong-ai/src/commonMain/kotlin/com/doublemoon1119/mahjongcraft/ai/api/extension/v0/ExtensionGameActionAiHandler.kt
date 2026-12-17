package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 將一種擴充動作轉換成 AI 可執行命令的策略。
 *
 * 登記後同一個實例供所有對局共用，不同對局可能同時呼叫 [createCandidates]。實作必須能同時使用：
 * - 每次轉換的中間結果放在區域變數或每次新建的物件裡，不放在實例的可變欄位。
 * - 需要共用的資料只讀不寫，或自行保證執行緒安全。
 *
 * @param A 此策略能處理的擴充動作型別。
 */
fun interface ExtensionGameActionAiHandler<A : ExtensionGameAction> {
    /**
     * 依目前情境與這一局的規則模組建立命令候選，不直接執行命令。
     *
     * @param action 要轉換的擴充動作。
     * @param context 本次決策可見的桌況與合法動作。
     * @param module 本局使用的規則模組。
     * @return 可供策略評估的命令候選。沒有候選時為空清單。
     */
    fun createCandidates(
        action: A,
        context: AiDecisionContext,
        module: MahjongRuleModule<*>,
    ): List<ExtensionCommandCandidate>
}
