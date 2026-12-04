package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [RoundConclusionClaims] 與 [RoundConclusionClaimScope] 登記與巢狀範圍的測試。 */
class RoundConclusionClaimsTest {
    /** 範圍內採用的憑據登記到範圍結束為止，結束時無論成功或失敗都移除。 */
    @Test
    fun `a scope claims accepted credentials until it closes`() = runTest {
        val claims = RoundConclusionClaims()
        val game = pendingGame(instance = 3L)
        val credential = RoundConclusionCredential.of(game)

        claims.withScope(game.id) { scope ->
            scope.accept(credential, game.tableState)
            assertTrue(claims.isClaimed(game))
            assertTrue(scope.holds(credential))
            assertEquals(listOf(credential), scope.credentials)
            assertEquals(listOf(ClaimedRoundConclusion(credential, game.tableState)), scope.conclusions)
        }
        assertFalse(claims.isClaimed(game))

        assertFailsWith<IllegalStateException> {
            claims.withScope(game.id) { scope ->
                scope.accept(credential, game.tableState)
                error("boom")
            }
        }
        assertFalse(claims.isClaimed(game))
    }

    /** 同一層的本局收尾依提交順序列出，各自帶著登記它的寫入讀到的桌況。 */
    @Test
    fun `a scope lists its conclusions in commit order`() = runTest {
        val claims = RoundConclusionClaims()
        val first = pendingGame(instance = 3L)
        val second = first.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(4L))
        val secondTable = first.tableState.copy(comboCount = first.tableState.comboCount + 1)

        val conclusions = claims.withScope(first.id) { scope ->
            scope.accept(RoundConclusionCredential.of(first), first.tableState)
            scope.accept(RoundConclusionCredential.of(second), secondTable)
            scope.conclusions
        }

        val expected = listOf(
            ClaimedRoundConclusion(RoundConclusionCredential.of(first), first.tableState),
            ClaimedRoundConclusion(RoundConclusionCredential.of(second), secondTable),
        )
        assertEquals(expected, conclusions)
    }

    /** 登記只對應同一份待完成流程：同實例但換了局或流程的對局不算登記中。 */
    @Test
    fun `a claim only covers the exact transition`() = runTest {
        val claims = RoundConclusionClaims()
        val game = pendingGame(instance = 3L)

        claims.withScope(game.id) { scope ->
            scope.accept(RoundConclusionCredential.of(game), game.tableState)
            assertFalse(claims.isClaimed(game.copy(openingGeneration = game.openingGeneration + 1)))
            assertFalse(claims.isClaimed(game.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(3L))))
            assertFalse(claims.isClaimed(game.copy(pendingTransition = PendingGameTransition.AdvanceRound)))
        }
    }

    /** 巢狀範圍共用生命週期：每層只看到自己的憑據與前像，內層結束不移除登記，最外層結束時一併移除。 */
    @Test
    fun `nested scopes share the outermost lifetime`() = runTest {
        val claims = RoundConclusionClaims()
        val outerGame = pendingGame(instance = 3L)
        val innerGame = outerGame.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(4L))
        val outerCredential = RoundConclusionCredential.of(outerGame)
        val innerCredential = RoundConclusionCredential.of(innerGame)
        val innerTable = innerGame.tableState.copy(comboCount = innerGame.tableState.comboCount + 1)

        claims.withScope(outerGame.id) { outer ->
            outer.accept(outerCredential, outerGame.tableState)
            claims.withScope(outerGame.id) { inner ->
                inner.accept(innerCredential, innerTable)
                assertEquals(listOf(ClaimedRoundConclusion(innerCredential, innerTable)), inner.conclusions)
                assertTrue(inner.holds(outerCredential))
            }
            assertEquals(listOf(ClaimedRoundConclusion(outerCredential, outerGame.tableState)), outer.conclusions)
            assertTrue(claims.isClaimed(innerGame))
            assertTrue(outer.holds(innerCredential))
        }
        assertFalse(claims.isClaimed(outerGame))
        assertFalse(claims.isClaimed(innerGame))
    }

    /** 另一個場地的範圍不沿用外層，也不收下別的場地的憑據。 */
    @Test
    fun `scopes are per venue`() = runTest {
        val claims = RoundConclusionClaims()
        val game = pendingGame(instance = 3L)
        val other = Uuid.random()

        claims.withScope(game.id) {
            claims.withScope(other) { scope ->
                scope.accept(RoundConclusionCredential.of(game), game.tableState)
                assertTrue(scope.credentials.isEmpty())
            }
            assertTrue(currentRoundConclusionClaimScope(game.id) != null)
        }
        assertFalse(claims.isClaimed(game))
    }

    /** 舊範圍結束時，不移除之後以同一鍵登記的另一份憑據，例如同一場、同一實例但重新開局後的待完成流程。 */
    @Test
    fun `an old scope does not clear a newer claim`() = runTest {
        val claims = RoundConclusionClaims()
        val old = pendingGame(instance = 3L)
        val newer = old.copy(openingGeneration = old.openingGeneration + 1)

        claims.withScope(old.id) { oldScope ->
            oldScope.accept(RoundConclusionCredential.of(old), old.tableState)
            claims.add(RoundConclusionCredential.of(newer))
        }

        assertTrue(claims.isClaimed(newer))
        assertFalse(claims.isClaimed(old))
    }

    /** 範圍結束後才被採用的憑據立即撤回，不留下登記。 */
    @Test
    fun `a credential accepted after the scope closed is not kept`() = runTest {
        val claims = RoundConclusionClaims()
        val game = pendingGame(instance = 3L)
        var escaped: RoundConclusionClaimScope? = null

        claims.withScope(game.id) { escaped = it }
        val scope = checkNotNull(escaped)
        scope.accept(RoundConclusionCredential.of(game), game.tableState)

        assertFalse(claims.isClaimed(game))
        assertFalse(scope.holds(RoundConclusionCredential.of(game)))
    }

    /** 續打等待與其他帶實例的待完成流程一樣可以登記；換成同一局的另一次等待後不再算登記中。 */
    @Test
    fun `a continuation wait can be claimed`() = runTest {
        val claims = RoundConclusionClaims()
        val waiting = pendingGame(instance = 2L).copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 2L))

        claims.withScope(waiting.id) { scope ->
            scope.accept(RoundConclusionCredential.of(waiting), waiting.tableState)
            assertTrue(claims.isClaimed(waiting))
            assertFalse(claims.isClaimed(waiting.copy(pendingTransition = PendingGameTransition.AwaitContinuationPresentation(instance = 3L))))
        }
        assertFalse(claims.isClaimed(waiting))
    }

    /**
     * 掛著 [PendingGameTransition.ConcludeRound] 的對局。
     *
     * @param instance 實例編號。
     * @return 對局。
     */
    private fun pendingGame(instance: Long): Game {
        val table = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, config = RiichiRuleConfig())
        return Game(
            tableState = table,
            flowConfig = GameFlowConfig(),
            pendingTransition = PendingGameTransition.ConcludeRound(instance = instance, previousTableState = table, winBasis = null),
            openingGeneration = 1L,
            decisionRevision = instance,
        )
    }
}
