package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.DecisionSubmissionOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameCommandResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultKindDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 將 final submission 的所有正常結果與可以隔離的失敗收斂成單一 ACK 結果。
 *
 * @param failurePolicy 判斷提交中丟出的失敗能否收斂為回覆。協程取消與無法隔離的失敗原樣往外傳。
 * @param isAccepted 查詢對局是否已接受這次提交的命令。
 * @param onFailure 可以隔離的失敗發生時的通知回呼。
 * @param process 執行提交並取得結果的掛起操作。
 * @return 提交結果。操作發生可以隔離的失敗時：
 *   - 對局已接受命令時為 [PlayerDecisionSubmissionResultKindDto.ACCEPTED]。
 *   - 其他情況為 [PlayerDecisionSubmissionResultKindDto.REJECTED]。
 */
internal suspend fun resolveFinalDecisionSubmission(
    failurePolicy: ExtensionFailurePolicy,
    isAccepted: () -> Boolean,
    onFailure: (Throwable) -> Unit = {},
    process: suspend () -> PlayerDecisionSubmissionResultKindDto,
): PlayerDecisionSubmissionResultKindDto = try {
    process()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (throwable: Throwable) {
    if (!failurePolicy.isIsolatable(throwable)) throw throwable
    onFailure(throwable)
    isolatedFailureResult(accepted = isAccepted())
}

/**
 * 執行一次提交；提交被取消或發生往外傳的失敗時，若對局已接受命令，補送一次已接受的回覆，再把原本的取消或失敗往外傳。
 *
 * - 補送不受取消影響。
 * - 補送時的失敗附在原本的失敗上，不取代它；兩者是同一個物件時不附。
 *
 * @param isAccepted 查詢對局是否已接受這次提交的命令。
 * @param replyAccepted 送出已接受的回覆。
 * @param submit 執行提交並送出正常回覆的掛起操作。
 */
@Suppress("SuspendFunSwallowedCancellation") // 被取消時先補送回覆，再把同一個取消往外丟，取消沒有被吞掉。
internal suspend fun replyingAcceptedOnFailure(
    isAccepted: () -> Boolean,
    replyAccepted: suspend () -> Unit,
    submit: suspend () -> Unit,
) {
    try {
        submit()
    } catch (failure: Throwable) {
        if (isAccepted()) {
            withContext(NonCancellable) {
                try {
                    replyAccepted()
                } catch (replyFailure: Throwable) {
                    failure.addSuppressed(replyFailure)
                }
            }
        }
        throw failure
    }
}

/**
 * 命令執行途中發生可以隔離的失敗時回覆的結果。
 *
 * @param accepted 對局是否已接受命令。
 * @return 對局已接受命令時為 [PlayerDecisionSubmissionResultKindDto.ACCEPTED]，否則為 [PlayerDecisionSubmissionResultKindDto.REJECTED]。
 */
internal fun isolatedFailureResult(accepted: Boolean): PlayerDecisionSubmissionResultKindDto = if (accepted) {
    PlayerDecisionSubmissionResultKindDto.ACCEPTED
} else {
    PlayerDecisionSubmissionResultKindDto.REJECTED
}

/**
 * 命令結果對應的回覆種類，見 [GameCommandResult.submissionOutcome]。
 *
 * @return 回覆給客戶端的提交結果種類。
 */
internal fun GameCommandResult.toSubmissionResultKind(): PlayerDecisionSubmissionResultKindDto = when (submissionOutcome) {
    DecisionSubmissionOutcome.ACCEPTED -> PlayerDecisionSubmissionResultKindDto.ACCEPTED
    DecisionSubmissionOutcome.STALE -> PlayerDecisionSubmissionResultKindDto.STALE
    DecisionSubmissionOutcome.REJECTED -> PlayerDecisionSubmissionResultKindDto.REJECTED
}

/**
 * 依已取得的命令結果做提交後的處理，再回傳這個結果對應的提交結果：
 *
 * - 命令沒有被接受時以 [publishRejection] 告訴玩家，見 [GameCommandResult.rejectionFeedback]。
 * - 依 [GameCommandResult.requestsAdvance] 請求推進一次。
 * - 這兩項各自發生可以隔離的失敗時交給 [onFailure]，不影響另一項，也不改變回傳的提交結果。協程取消與無法隔離的失敗原樣往外傳。
 *
 * @param result 命令結果。
 * @param failurePolicy 判斷失敗能否隔離。
 * @param onFailure 可以隔離的失敗發生時的通知回呼。
 * @param publishRejection 把拒絕原因告訴玩家。
 * @param requestAdvance 請求推進。
 * @return [toSubmissionResultKind] 的結果。
 */
internal suspend fun completeCommandSubmission(
    result: GameCommandResult,
    failurePolicy: ExtensionFailurePolicy,
    onFailure: (Throwable) -> Unit,
    publishRejection: suspend (GameError) -> Unit,
    requestAdvance: suspend () -> Unit,
): PlayerDecisionSubmissionResultKindDto {
    result.rejectionFeedback?.let { error -> isolating(failurePolicy, onFailure) { publishRejection(error) } }
    if (result.requestsAdvance) isolating(failurePolicy, onFailure) { requestAdvance() }
    return result.toSubmissionResultKind()
}

/**
 * 執行 [action]，可以隔離的失敗交給 [onFailure]。
 *
 * @param failurePolicy 判斷失敗能否隔離。
 * @param onFailure 可以隔離的失敗發生時的通知回呼。
 * @param action 要執行的操作。
 */
private suspend fun isolating(failurePolicy: ExtensionFailurePolicy, onFailure: (Throwable) -> Unit, action: suspend () -> Unit) {
    try {
        action()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        if (!failurePolicy.isIsolatable(throwable)) throw throwable
        onFailure(throwable)
    }
}
