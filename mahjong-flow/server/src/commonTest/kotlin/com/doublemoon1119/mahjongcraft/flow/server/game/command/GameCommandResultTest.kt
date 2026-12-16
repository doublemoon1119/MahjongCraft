package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionSubmissionOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [GameCommandResult] 的提交結果、拒絕回饋與推進請求。 */
class GameCommandResultTest {
    /**
     * 提交結果：
     *
     * - 已生效或合法成功時接受，包括之後被拒絕、銜接中止或局面被取代。
     * - 沒有生效而局面已被取代時回報過期。
     * - 其他拒絕都是拒絕。
     */
    @Test
    fun `command results map to submission outcomes`() {
        val gameId = Uuid.random()
        val superseded = Outcome.Error(GameError.Superseded(gameId))
        val rejected = Outcome.Error(GameError.NotPlayersTurn(Uuid.random(), gameId))
        val cases = listOf(
            GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Completed) to DecisionSubmissionOutcome.ACCEPTED,
            GameCommandResult(Outcome.Success(Unit), applied = false, followUp = CommandFollowUp.Completed) to DecisionSubmissionOutcome.ACCEPTED,
            GameCommandResult(rejected, applied = true, followUp = CommandFollowUp.Aborted("test:reason")) to DecisionSubmissionOutcome.ACCEPTED,
            GameCommandResult(superseded, applied = true, followUp = CommandFollowUp.Stopped) to DecisionSubmissionOutcome.ACCEPTED,
            GameCommandResult(superseded, applied = false, followUp = CommandFollowUp.Stopped) to DecisionSubmissionOutcome.STALE,
            GameCommandResult(rejected, applied = false, followUp = CommandFollowUp.Completed) to DecisionSubmissionOutcome.REJECTED,
        )

        cases.forEach { (result, expected) -> assertEquals(expected, result.submissionOutcome, "result: $result") }
    }

    /**
     * 拒絕回饋只給沒有被接受、這一場也沒有中止的命令：
     *
     * - 部分採用或沒有寫入的成功已被接受，不回饋。
     * - 命令本身或之後的銜接中止這一場時，中止已另外通知，不回饋。
     */
    @Test
    fun `rejection feedback skips accepted and aborted commands`() {
        val gameId = Uuid.random()
        val rejection = GameError.UnsupportedAction(gameId, Uuid.random())
        val aborted = GameError.MatchAborted(gameId, "test")
        val cases = listOf(
            GameCommandResult(Outcome.Error(rejection), applied = false, followUp = CommandFollowUp.Completed) to rejection,
            GameCommandResult(Outcome.Error(rejection), applied = true, followUp = CommandFollowUp.Stopped) to null,
            GameCommandResult(Outcome.Success(Unit), applied = false, followUp = CommandFollowUp.Completed) to null,
            GameCommandResult(Outcome.Error(aborted), applied = false, followUp = CommandFollowUp.Stopped) to null,
            GameCommandResult(Outcome.Error(rejection), applied = false, followUp = CommandFollowUp.Aborted("test")) to null,
        )

        cases.forEach { (result, expected) -> assertEquals(expected, result.rejectionFeedback, "result: $result") }
    }

    /**
     * 命令之後請求推進，除了：
     *
     * - 命令本身或之後的銜接中止這一場，包括命令已部分採用時。
     * - 強制自動操作中的玩家送出、沒有被接受的命令。
     * - 局面已被取代、沒有被接受的命令。
     */
    @Test
    fun `advance is requested unless the match aborted or the command was ignored`() {
        val gameId = Uuid.random()
        val playerId = Uuid.random()
        val rejection = GameError.UnsupportedAction(gameId, Uuid.random())
        val aborted = GameError.MatchAborted(gameId, "test")
        val forced = GameError.ForcedAutoPlayActive(playerId, gameId)
        val stale = GameError.Superseded(gameId)
        val cases = listOf(
            GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Completed) to true,
            GameCommandResult(Outcome.Error(rejection), applied = false, followUp = CommandFollowUp.Completed) to true,
            GameCommandResult(Outcome.Error(aborted), applied = false, followUp = CommandFollowUp.Stopped) to false,
            GameCommandResult(Outcome.Error(aborted), applied = true, followUp = CommandFollowUp.Stopped) to false,
            GameCommandResult(Outcome.Error(rejection), applied = true, followUp = CommandFollowUp.Aborted("test")) to false,
            GameCommandResult(Outcome.Error(forced), applied = false, followUp = CommandFollowUp.Completed) to false,
            GameCommandResult(Outcome.Error(forced), applied = true, followUp = CommandFollowUp.Stopped) to true,
            GameCommandResult(Outcome.Error(stale), applied = false, followUp = CommandFollowUp.Stopped) to false,
            GameCommandResult(Outcome.Error(stale), applied = true, followUp = CommandFollowUp.Stopped) to true,
        )

        cases.forEach { (result, expected) -> assertEquals(expected, result.requestsAdvance, "result: $result") }
    }
}
