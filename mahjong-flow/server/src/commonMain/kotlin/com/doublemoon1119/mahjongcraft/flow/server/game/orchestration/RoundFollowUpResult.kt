package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome

/**
 * [RoundConclusionFollowUp] 接續一次命令、規則選擇收斂或待完成流程的結果。
 */
internal sealed interface RoundFollowUpResult {
    /**
     * 已處理，或沒有需要接續的事。例如發布規則專屬結果、排定或完成一般流局結算、開啟規則選擇或排定換局。
     */
    data object Handled : RoundFollowUpResult

    /**
     * 對局已不是接續開始時的局面，或接續的步驟已不適用，這次不再往下處理；另一個工作已接手或局面已改變。
     * 這之前已提交的寫入與已發布的呈現保留。自動推進遇到時停止這一輪。
     */
    data object Stale : RoundFollowUpResult

    /**
     * 規則違反契約而中止這一場。
     *
     * @property error 取代原結果的中止錯誤。
     */
    data class Aborted(val error: Outcome.Error<GameError>) : RoundFollowUpResult
}

/**
 * 換成恢復流程使用的結果。
 *
 * @return [RoundFollowUpResult.Handled] 為成功，[RoundFollowUpResult.Stale] 為 null，[RoundFollowUpResult.Aborted] 為中止錯誤。
 */
internal fun RoundFollowUpResult.toResumeOutcome(): Outcome<Unit, GameError>? = when (this) {
    RoundFollowUpResult.Handled -> Outcome.Success(Unit)
    RoundFollowUpResult.Stale -> null
    is RoundFollowUpResult.Aborted -> error
}
