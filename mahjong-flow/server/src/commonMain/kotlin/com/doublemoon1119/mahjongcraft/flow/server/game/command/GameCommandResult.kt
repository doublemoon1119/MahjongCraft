package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionSubmissionOutcome

/**
 * 一次命令的結果。命令本身的結果、是否生效與之後的系統銜接分開記錄。
 *
 * @property outcome 命令本身的結果：
 *   - 命令被拒絕（包括牌山已摸完）時保留拒絕，之後的銜接不改變它。
 *   - 命令本身因規則違反契約而中止這一場時為 [GameError.MatchAborted]；中止依據已過期而沒有中止時為 [GameError.GameNotFound]。
 *   - 送出時讀到的那一場在命令寫入之前已被取代或移除，或對局已不在等送出者看到的決策時為 [GameError.Superseded]。
 * @property applied 命令是否有改變對局的寫入已生效。命令之後被拒絕或中止時，已生效的寫入仍保留。
 * @property followUp 之後的系統銜接。銜接中止這一場時，[outcome] 仍是命令本身的結果。
 */
data class GameCommandResult(
    val outcome: Outcome<Unit, GameError>,
    val applied: Boolean,
    val followUp: CommandFollowUp,
) {
    /** 對局是否已接受這個命令：已有生效的寫入，或命令合法成功。 */
    val accepted: Boolean get() = applied || outcome is Outcome.Success

    /** 命令是否完成了玩家的這次決策：已有生效的寫入，而且命令成功。 */
    val completed: Boolean get() = applied && outcome is Outcome.Success

    /**
     * 回覆給送出者的提交結果：
     *
     * - 對局已接受命令（已有生效的寫入，或命令合法成功）→ [DecisionSubmissionOutcome.ACCEPTED]。
     * - 命令沒有生效，而且送出時的那一場已被取代 → [DecisionSubmissionOutcome.STALE]。
     * - 其他 → [DecisionSubmissionOutcome.REJECTED]。
     */
    val submissionOutcome: DecisionSubmissionOutcome get() = when {
        accepted -> DecisionSubmissionOutcome.ACCEPTED
        error is GameError.Superseded -> DecisionSubmissionOutcome.STALE
        else -> DecisionSubmissionOutcome.REJECTED
    }

    /** 要另外告訴送出者的拒絕：命令沒有被接受，而且這一場沒有中止。中止已通知全部參與者與觀察者，不再重複。沒有時為 null。 */
    val rejectionFeedback: GameError? get() = error?.takeUnless { accepted || abortedMatch }

    /**
     * 命令之後是否要請求推進：即使命令被拒絕，其他 AI 或強制自動操作的玩家仍然可能有動作要做。
     *
     * - 這一場已中止時不請求。
     * - 強制自動操作中的玩家送出的命令沒有被接受時，視為完全沒發生過，不請求。
     * - 命令因局面已被取代或決策已改變（[GameError.Superseded]）而沒有被接受時不請求：命令沒有執行，改變局面的一方負責推進。
     */
    val requestsAdvance: Boolean
        get() = !abortedMatch && (accepted || (error !is GameError.ForcedAutoPlayActive && error !is GameError.Superseded))

    /** 命令本身的拒絕。命令成功時為 null。 */
    private val error: GameError? get() = (outcome as? Outcome.Error)?.error

    /** 命令或它的銜接是否已中止這一場。 */
    private val abortedMatch: Boolean get() = error is GameError.MatchAborted || followUp is CommandFollowUp.Aborted
}
