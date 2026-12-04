package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import kotlin.uuid.Uuid

// GameFlowCoordinator 自動推進三段之間傳遞的結果型別。

/** 自動推進第一段本體的結果：處理完的一步，或待條件中止的擷取失敗。 */
internal sealed interface PreparationResult

/**
 * 擷取失敗，待以這一步的規則失敗紀錄條件中止，見 [RuleFailureLedger]。
 *
 * @property failure 擷取的失敗。
 */
internal data class CaptureFailed(val failure: Throwable) : PreparationResult

/** 自動推進第一段的結果。 */
internal sealed interface PreparedStep : PreparationResult {
    /**
     * 這一步已處理完。
     *
     * @property stopped 這一步要求停止本輪推進，例如沒有可做的事、呈現忙碌、過期或中止未被採用。
     */
    data class Done(val stopped: Boolean) : PreparedStep

    /**
     * 輪到 AI，待計算決策。
     *
     * @property request 擷取的請求。
     * @property input 擷取時讀到的對局與版本，計算失敗時的中止依據。
     */
    data class Compute(val request: AutomatedDecisionRequest, val input: VersionedGame) : PreparedStep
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
     * 計算失敗。規則造成時以擷取時的依據記在這一步的紀錄中，見 [RuleFailureLedger]。
     *
     * @property failure 計算的失敗。
     */
    data class Failed(val failure: Throwable) : ComputedDecision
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

/**
 * 自動推進一步的結果。
 *
 * @property lastReceipt 這一步提交、改變這個場地對局的最後一筆交易回執。沒有提交時為 null。
 * @property stopped 這一步要求停止本輪推進，例如過期、中止未被採用或已採用的中止。已採用的中止有提交，[lastReceipt] 仍是它的回執。
 */
internal data class AutomatedStepOutcome(val lastReceipt: VenueCommitReceipt?, val stopped: Boolean) {
    /** 這一步確實改變了對局，而且沒有要求停止。 */
    val progressed: Boolean get() = lastReceipt != null && !stopped
}

/**
 * 送出一筆自動決策的結果。
 *
 * @property result 命令或一次合法後備的結果，計時已依它調整。
 * @property applied 命令或後備是否有改變對局的寫入已生效。
 * @property stopped 這一步要停止：命令或後備的結果要求停止，或命令之後的系統銜接沒有完成（過期或中止）。
 */
internal data class SubmittedDecision(val result: Outcome<Unit, GameError>, val applied: Boolean, val stopped: Boolean) {
    /** 是否完成了玩家的這次決策：已有生效的寫入，而且結果成功。 */
    val completed: Boolean get() = applied && result is Outcome.Success
}
