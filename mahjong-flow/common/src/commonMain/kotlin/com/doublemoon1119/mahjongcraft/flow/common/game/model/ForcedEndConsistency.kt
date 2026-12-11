package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 確認強制結束本局與它的摘要一致，不論掛著哪種待完成流程。寫入登記與還原存檔共用：
 *
 * - 有本局的結算摘要時，本局以 [RoundConclusion.ForcedEnd] 結束若且唯若摘要的分類是 [RoundCompletionClassification.FORCED_END]。
 * - 強制結束的摘要分數等於桌況分數（強制結束不結算），指定的下一任莊家不是現任莊家。
 * - 沒有摘要而本局以 [RoundConclusion.ForcedEnd] 結束時，整場必須已結束，待完成流程只能是回房或沒有
 *   （終局寫入清除摘要、保留最後一局的桌況）。
 *
 * @receiver 要檢查的對局。
 * @throws IllegalArgumentException 不一致。
 */
fun Game.requireConsistentForcedEnd() {
    val forced = (tableState.turnPhase as? TurnPhase.RoundOver)?.conclusion == RoundConclusion.ForcedEnd
    val summary = roundCompletion
    if (summary == null) {
        require(!forced || (isMatchOver && (pendingTransition == null || pendingTransition == PendingGameTransition.ReturnToRoom))) {
            "A forced round end without its summary must belong to a completed match"
        }
        return
    }
    require(forced == (summary.classification == RoundCompletionClassification.FORCED_END)) {
        "A forced round end and its round completion summary must come together"
    }
    if (!forced) return
    require(summary.settledScoresByPlayerId == tableState.players.associate { it.id to it.score }) {
        "A forced round end summary must keep the table scores"
    }
    require((summary.transitionDirective as? RoundTransitionDirective.PassTo)?.nextDealerPlayerId != tableState.dealerPlayerId) {
        "A forced round end cannot pass the deal to the current dealer"
    }
}
