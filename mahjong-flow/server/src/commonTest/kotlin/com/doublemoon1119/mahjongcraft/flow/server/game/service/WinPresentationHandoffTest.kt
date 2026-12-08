package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationWinner
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [WinPresentationHandoff] 以憑據為鍵的暫存、取用與清理測試。 */
class WinPresentationHandoffTest {
    /** 受測的和牌呈現交接暫存。 */
    private val handoff = WinPresentationHandoff()

    /** 一般流程的登記表。 */
    private val claims = RoundConclusionClaims()

    /** 暫存內容所屬的對局。 */
    private val gameId = Uuid.random()

    /** 暫存內容所屬的場次。 */
    private val matchId = Uuid.random()

    /** 和牌使用的贏家識別碼。 */
    private val winnerId = Uuid.random()

    /** 結束本局那筆寫入的憑據。 */
    private val credential = credential(instance = 3L)

    /** 登記憑據時交給範圍的桌況。 */
    private val previousTableState = FakeTableStateFactory.create(id = gameId)

    /** 範圍登記著憑據時暫存，取走後即清空。 */
    @Test
    fun `a presentation staged for a held credential is taken once`() = runTest {
        val staged = presentationFor(winnerId)
        claims.withScope(gameId) { scope ->
            scope.accept(credential, previousTableState)
            assertTrue(handoff.stage(credential, staged))

            assertSame(staged, handoff.take(credential))
            assertNull(handoff.take(credential))
        }
    }

    /** 沒有範圍，或範圍沒有登記這份憑據時不暫存。 */
    @Test
    fun `a presentation is not staged without a scope holding the credential`() = runTest {
        assertFalse(handoff.stage(credential, presentationFor(winnerId)))
        claims.withScope(gameId) { scope ->
            scope.accept(credential(instance = 4L), previousTableState)
            assertFalse(handoff.stage(credential, presentationFor(winnerId)))
        }
        assertNull(handoff.take(credential))
    }

    /** 另一次收尾的憑據取不到這次的內容。 */
    @Test
    fun `another credential never receives the presentation`() = runTest {
        val other = credential(instance = 4L)
        claims.withScope(gameId) { scope ->
            scope.accept(credential, previousTableState)
            scope.accept(other, previousTableState)
            handoff.stage(credential, presentationFor(winnerId))

            assertNull(handoff.take(other))
            assertNotNull(handoff.take(credential))
        }
    }

    /** 範圍結束時丟棄沒有被取走的內容，結束後晚到的暫存也不留下。 */
    @Test
    fun `closing the scope discards untaken and late presentations`() = runTest {
        var escaped: RoundConclusionClaimScope? = null
        claims.withScope(gameId) { scope ->
            escaped = scope
            scope.accept(credential, previousTableState)
            handoff.stage(credential, presentationFor(winnerId))
        }
        assertNull(handoff.take(credential))

        withContext(assertNotNull(escaped)) {
            assertFalse(handoff.stage(credential, presentationFor(winnerId)))
        }
        assertNull(handoff.take(credential))
    }

    /** [WinPresentationHandoff.discard] 只清掉同一場地、同一場次尚未取走的內容，同場地之後的場次與其他場地不受影響。 */
    @Test
    fun `discard clears staged presentations of the match`() = runTest {
        val otherVenue = Uuid.random()
        val otherCredential = credential(instance = 3L, venueId = otherVenue)
        val laterMatch = credential(instance = 4L).copy(matchId = Uuid.random())
        claims.withScope(gameId) { scope ->
            scope.accept(credential, previousTableState)
            scope.accept(laterMatch, previousTableState)
            handoff.stage(credential, presentationFor(winnerId))
            handoff.stage(laterMatch, presentationFor(winnerId))
            claims.withScope(otherVenue) { other ->
                other.accept(otherCredential, previousTableState)
                handoff.stage(otherCredential, presentationFor(winnerId))

                handoff.discard(gameId, matchId)

                assertNull(handoff.take(credential))
                assertNotNull(handoff.take(laterMatch))
                assertNotNull(handoff.take(otherCredential))
            }
        }
    }

    /**
     * 建立一份本局結算後待完成流程的憑據。
     *
     * @param instance 實例編號。
     * @param venueId 場地。
     * @return 憑據。
     */
    private fun credential(instance: Long, venueId: Uuid = gameId) = RoundConclusionCredential(
        venueId = venueId,
        matchId = matchId,
        roundSerial = 1,
        openingGeneration = 1L,
        loadGeneration = 0L,
        transition = PendingGameTransition.BeginRoundEndDecision(instance),
    )

    /**
     * 建立最小可用的測試用呈現內容。
     *
     * @param winnerId 贏家識別碼。
     * @return 只包含指定贏家的測試用結算呈現。
     */
    private fun presentationFor(winnerId: Uuid): SettledWinPresentation {
        val winningTileId = Uuid.random()
        return SettledWinPresentation(
            winnerPlayerIds = setOf(winnerId),
            celebration = WinCelebrationRequest(
                winningTileId = winningTileId,
                isTsumo = true,
                revealsWinnerHands = true,
                winners = listOf(WinCelebrationWinner(0)),
            ),
            settlement = WinSettlementPresentationRequest(
                outcomeId = "mahjongcraft:tsumo",
                ruleModuleId = "mahjongcraft:riichi",
                isTsumo = true,
                winners = listOf(
                    element = WinSettlementWinnerPresentation(
                        playerId = winnerId,
                        seatIndex = 0,
                        responsiblePlayerId = null,
                        totalScore = 8000,
                        standingTileIds = emptyList(),
                        melds = emptyList(),
                        winningTileId = winningTileId,
                        detailFields = emptyList(),
                    ),
                ),
                ranking = ScoreRankingPresentation(
                    players = listOf(
                        element = ScoreRankingPlayer(winnerId, 0, isAi = false, previousScore = 25_000, currentScore = 33_000, previousRank = 1, currentRank = 1),
                    ),
                ),
            ),
        )
    }
}
