package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import kotlin.uuid.Uuid

// GameFlowCoordinator 自動推進三段之間傳遞的結果型別。

/** 自動推進第一段本體的結果：處理完的一步，或待條件中止的擷取失敗。 */
internal sealed interface PreparationResult

/**
 * 擷取失敗，待以擷取時的遊戲條件中止。
 *
 * @property basis 擷取時的遊戲。
 * @property failure 擷取的失敗。
 */
internal data class CaptureFailed(val basis: Game, val failure: Throwable) : PreparationResult

/** 自動推進第一段的結果。 */
internal sealed interface PreparedStep : PreparationResult {
    /**
     * 這一步已處理完。
     *
     * @property progressed 權威狀態是否前進。
     */
    data class Done(val progressed: Boolean) : PreparedStep

    /**
     * 輪到 AI，待計算決策。
     *
     * @property request 擷取的請求。
     * @property stepStart 步驟開始時的遊戲，提交途中失敗時的中止依據。
     * @property stepBefore 初次校正計時後的遊戲，進展比較基準。
     */
    data class Compute(val request: AutomatedDecisionRequest, val stepStart: Game, val stepBefore: Game) : PreparedStep
}

/**
 * 伺服器替真人執行的一個命令。
 *
 * @property playerId 被代為操作的真人。
 * @property command 要執行的命令。
 * @property forced 真人已耗盡思考時間、由伺服器代打時為 true；依真人本局自動設定執行時為 false。
 */
internal data class HumanAction(val playerId: Uuid, val command: GameCommand, val forced: Boolean)

/** 待計算的 AI 請求。 */
internal sealed interface AutomatedDecisionRequest {
    /** 擷取時的遊戲。 */
    val basis: Game

    /**
     * 一般 AI 回合或反應。
     *
     * @property request 擷取的請求。
     */
    data class Turn(val request: AiTurnRequest) : AutomatedDecisionRequest {
        override val basis: Game get() = request.basis
    }

    /**
     * AI 的規則選擇。
     *
     * @property pending 擷取的請求。
     */
    data class RuleDecision(val pending: RuleDecisionCapture.Pending) : AutomatedDecisionRequest {
        override val basis: Game get() = pending.request.basis
    }
}

/** 自動推進第二段的結果。 */
internal sealed interface ComputedDecision {
    /**
     * 一般 AI 的決策。
     *
     * @property decision 決策。
     */
    data class Turn(val decision: AiTurnDecision) : ComputedDecision

    /**
     * AI 的規則選擇提交。
     *
     * @property decision 決策。
     */
    data class RuleDecision(val decision: AutomatedRuleDecision) : ComputedDecision

    /** 這一局已有策略呼叫正在計算，沒有產生決策。 */
    data object NoDecision : ComputedDecision

    /**
     * 計算失敗。
     *
     * @property basis 擷取時的遊戲，條件中止的依據。
     * @property failure 計算的失敗。
     */
    data class Failed(val basis: Game, val failure: Throwable) : ComputedDecision
}

/** 擷取或計算的結果。 */
internal sealed interface CaptureResult<out T> {
    /**
     * 成功。
     *
     * @property value 結果。
     */
    data class Captured<T>(val value: T) : CaptureResult<T>

    /**
     * 可隔離的失敗。
     *
     * @property failure 失敗。
     */
    data class Failed(val failure: Throwable) : CaptureResult<Nothing>
}
