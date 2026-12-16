package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.CommandFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameCommandResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** Server final submission 單一結果出口的測試。 */
class DecisionSubmissionResultResolverTest {
    /** 接受、拒絕與 stale 都應保持原結果。 */
    @Test
    fun `test every normal result is preserved`() = runTest {
        PlayerDecisionSubmissionResultKindDto.entries.forEach { expected ->
            assertEquals(expected, resolveFinalDecisionSubmission(failurePolicy = ExtensionFailurePolicy.Default, isAccepted = { false }) { expected })
        }
    }

    /** 對局尚未接受命令時，可以隔離的失敗轉成 REJECTED，避免 final submission 遺失 ACK。 */
    @Test
    fun `test processing failure becomes rejected`() = runTest {
        var reported: Throwable? = null
        val result = resolveFinalDecisionSubmission(failurePolicy = ExtensionFailurePolicy.Default, isAccepted = { false }, onFailure = { reported = it }) {
            error("test failure")
        }

        assertEquals(PlayerDecisionSubmissionResultKindDto.REJECTED, result)
        assertEquals("test failure", reported?.message)
    }

    /** 對局已接受命令之後才發生可以隔離的失敗時，回覆 ACCEPTED，以失敗當下的接受狀態為準。 */
    @Test
    fun `test processing failure after the command is accepted stays accepted`() = runTest {
        var accepted = false
        val result = resolveFinalDecisionSubmission(failurePolicy = ExtensionFailurePolicy.Default, isAccepted = { accepted }) {
            accepted = true
            error("test failure after adoption")
        }

        assertEquals(PlayerDecisionSubmissionResultKindDto.ACCEPTED, result)
    }

    /**
     * 命令結果對應的回覆：
     *
     * - 已生效或合法成功時接受，包括之後被拒絕、銜接中止或局面被取代。
     * - 沒有生效而局面已被取代時回報過期。
     * - 其他拒絕都是拒絕。
     */
    @Test
    fun `test command results map to submission results`() {
        val gameId = Uuid.random()
        val superseded = Outcome.Error(GameError.Superseded(gameId))
        val rejected = Outcome.Error(GameError.NotPlayersTurn(Uuid.random(), gameId))
        val cases = listOf(
            GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Completed) to PlayerDecisionSubmissionResultKindDto.ACCEPTED,
            GameCommandResult(Outcome.Success(Unit), applied = false, followUp = CommandFollowUp.Completed) to PlayerDecisionSubmissionResultKindDto.ACCEPTED,
            GameCommandResult(rejected, applied = true, followUp = CommandFollowUp.Aborted("test:reason")) to PlayerDecisionSubmissionResultKindDto.ACCEPTED,
            GameCommandResult(superseded, applied = true, followUp = CommandFollowUp.Stopped) to PlayerDecisionSubmissionResultKindDto.ACCEPTED,
            GameCommandResult(superseded, applied = false, followUp = CommandFollowUp.Stopped) to PlayerDecisionSubmissionResultKindDto.STALE,
            GameCommandResult(rejected, applied = false, followUp = CommandFollowUp.Completed) to PlayerDecisionSubmissionResultKindDto.REJECTED,
            GameCommandResult(Outcome.Error(GameError.GameNotFound(gameId)), applied = false, followUp = CommandFollowUp.Stopped) to PlayerDecisionSubmissionResultKindDto.REJECTED,
        )

        cases.forEach { (result, expected) -> assertEquals(expected, result.toSubmissionResultKind(), "result: $result") }
    }

    /**
     * 取得命令結果之後，回饋或推進請求發生可以隔離的失敗時：
     *
     * - 回覆仍依命令結果（局面已改變仍是 STALE，已接受仍是 ACCEPTED）。
     * - 回饋失敗不影響推進請求，需要推進時只請求一次；每一次失敗都通報。
     */
    @Test
    fun `test failures after the command result keep its reply`() = runTest {
        val gameId = Uuid.random()
        val superseded = GameCommandResult(Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped)
        val partial = GameCommandResult(Outcome.Error(GameError.UnsupportedAction(gameId, Uuid.random())), applied = true, followUp = CommandFollowUp.Stopped)
        val cases = listOf(
            superseded to PlayerDecisionSubmissionResultKindDto.STALE,
            partial to PlayerDecisionSubmissionResultKindDto.ACCEPTED,
        )

        cases.forEach { (result, expected) ->
            val reported = mutableListOf<String?>()
            var publishes = 0
            var advances = 0
            val reply = completeCommandSubmission(
                result = result,
                failurePolicy = ExtensionFailurePolicy.Default,
                onFailure = { reported += it.message },
                publishRejection = {
                    publishes++
                    error("test publish failure")
                },
                requestAdvance = {
                    advances++
                    error("test advance failure")
                },
            )

            assertEquals(expected, reply, "result: $result")
            assertEquals(if (result.rejectionFeedback != null) 1 else 0, publishes, "result: $result")
            assertEquals(if (result.requestsAdvance) 1 else 0, advances, "result: $result")
            val failures = listOfNotNull("test publish failure".takeIf { publishes == 1 }, "test advance failure".takeIf { advances == 1 })
            assertEquals<List<String?>>(failures, reported, "result: $result")
        }
    }

    /** 取得命令結果之後的處理被取消，或發生無法隔離的失敗時原樣往外傳。 */
    @Test
    fun `test failures after the command result that cannot be isolated propagate`() = runTest {
        val result = GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Completed)
        assertFailsWith<CancellationException> {
            completeCommandSubmission(result, ExtensionFailurePolicy.Default, onFailure = {}, publishRejection = {}, requestAdvance = { throw CancellationException("test") })
        }
        assertFailsWith<LinkageError> {
            completeCommandSubmission(result, ExtensionFailurePolicy.Default, onFailure = {}, publishRejection = {}, requestAdvance = { throw LinkageError("test") })
        }
    }

    /**
     * 提交被取消或發生往外傳的失敗時：
     *
     * - 對局已接受命令時，即使已取消，仍補送一次已接受的回覆，再把原本的取消或失敗往外傳。
     * - 補送的失敗附在原本的失敗上；與原本的失敗是同一個物件時不附。
     * - 對局沒有接受命令，或提交正常結束時不補送。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `test an accepted command still replies when the submission fails`() = runTest {
        var replies = 0
        val replyAccepted: suspend () -> Unit = {
            yield()
            replies++
        }
        val cancelled = launch {
            replyingAcceptedOnFailure(isAccepted = { true }, replyAccepted = replyAccepted) { awaitCancellation() }
        }
        runCurrent()
        cancelled.cancelAndJoin()
        assertEquals(1, replies)

        val fatal = OutOfMemoryError("test fatal error")
        val replyFailure = IllegalStateException("test reply failure")
        val thrown = assertFailsWith<OutOfMemoryError> {
            replyingAcceptedOnFailure(isAccepted = { true }, replyAccepted = { throw replyFailure }) { throw fatal }
        }
        assertSame(fatal, thrown)
        assertEquals(listOf<Throwable>(replyFailure), fatal.suppressed.toList())

        val same = IllegalStateException("test same failure")
        assertFailsWith<IllegalStateException> {
            replyingAcceptedOnFailure(isAccepted = { true }, replyAccepted = { throw same }) { throw same }
        }
        assertTrue(same.suppressed.isEmpty())

        assertFailsWith<OutOfMemoryError> {
            replyingAcceptedOnFailure(isAccepted = { false }, replyAccepted = replyAccepted) { throw OutOfMemoryError("test fatal error") }
        }
        replyingAcceptedOnFailure(isAccepted = { true }, replyAccepted = replyAccepted) {}
        assertEquals(1, replies)
    }

    /** Coroutine 取消必須繼續向外傳播，不能偽裝成一般玩家操作遭拒。 */
    @Test
    fun `test cancellation is rethrown`() = runTest {
        assertFailsWith<CancellationException> {
            resolveFinalDecisionSubmission(failurePolicy = ExtensionFailurePolicy.Default, isAccepted = { false }) { throw CancellationException("test cancellation") }
        }
    }

    /** 類別連結錯誤由擴充失敗判斷隔離成 REJECTED。記憶體不足等嚴重錯誤原樣往外傳。 */
    @Test
    fun `test linkage errors are rejected and fatal errors are rethrown`() = runTest {
        val policy = LinkageIsolatingExtensionFailurePolicy()

        val result = resolveFinalDecisionSubmission(failurePolicy = policy, isAccepted = { false }) { throw NoClassDefFoundError("com/example/Missing") }

        assertEquals(PlayerDecisionSubmissionResultKindDto.REJECTED, result)
        assertFailsWith<OutOfMemoryError> {
            resolveFinalDecisionSubmission(failurePolicy = policy, isAccepted = { false }) { throw OutOfMemoryError("test fatal error") }
        }
    }
}
