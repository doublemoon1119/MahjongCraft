package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 把命令在交易內回報的牌山已摸完（[GameError.WallExhausted]）記成持久的 [PendingGameTransition.ResolveExhaustedWall]。
 *
 * 只在下列條件都成立時記錄，否則回報照舊、不寫入：
 *
 * - 命令沒有改變對局（候選等於交易讀到的對局）。
 * - 回報的場地與依據等於交易讀到的局面（含決策修訂）。
 * - 場次未結束、本局進行中、沒有本局的結算摘要，也沒有待完成流程與開著的規則選擇。
 */
internal object ExhaustedWallRecording {
    /**
     * 依回報算出要寫入的對局。
     *
     * @param previous 交易讀到的對局。
     * @param candidate 命令算出的候選。
     * @param report 命令回報的牌山已摸完。沒有回報時為 null。
     * @return 掛上 [PendingGameTransition.ResolveExhaustedWall] 的對局。不記錄時為 null。
     */
    fun recorded(previous: Game?, candidate: Game?, report: GameError.WallExhausted?): Game? {
        if (report == null || previous == null || candidate != previous) return null
        if (report.gameId != previous.id || report.basis != RoundDecisionBasis.of(previous) || !isRecordable(previous)) return null
        return recordedOn(previous)
    }

    /**
     * [candidate] 是否正是在 [previous] 上記錄牌山已摸完的結果。
     *
     * @param previous 寫入前的對局。
     * @param candidate 候選。
     * @return 是時為 true。
     */
    fun isRecording(previous: Game, candidate: Game): Boolean = isRecordable(previous) && candidate == recordedOn(previous)

    /**
     * [game] 是否可以記錄牌山已摸完。
     *
     * @param game 交易讀到的對局。
     * @return 可以記錄時為 true。
     */
    private fun isRecordable(game: Game): Boolean = !game.isMatchOver &&
        game.pendingTransition == null &&
        game.pendingRuleDecision == null &&
        game.roundCompletion == null &&
        game.tableState.turnPhase !is TurnPhase.RoundOver

    /**
     * 在 [game] 上掛上牌山已摸完。
     *
     * @param game 可以記錄的對局。
     * @return 只差待完成流程的對局，實例是這筆寫入提交後的決策修訂。
     */
    private fun recordedOn(game: Game): Game = game.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(game.nextDecisionRevision()))
}
