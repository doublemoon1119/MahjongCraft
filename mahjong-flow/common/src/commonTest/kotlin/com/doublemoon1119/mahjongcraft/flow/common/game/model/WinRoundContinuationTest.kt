package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.applyTo
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.uuid.Uuid
/** [WinRoundDirective.ContinueRound.applyTo] 的驗證與套用行為測試。 */
class WinRoundContinuationTest {
    private val fourPlayers = List(4) { FakeMahjongPlayerFactory.create() }

    /** 正常套用時應把新標記的玩家併入 `finishedPlayerIds`，並將回合交給 `nextPlayerId`。 */
    @Test
    fun `applyTo marks newly finished players and advances turn to nextPlayerId`() {
        val state = FakeTableStateFactory.create(
            players = fourPlayers,
            currentPlayerIndex = 0,
            turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(fourPlayers[0].id))),
        )
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(fourPlayers[0].id),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )

        val updated = directive.applyTo(state, setOf(fourPlayers[0].id))

        assertEquals(setOf(fourPlayers[0].id), updated.finishedPlayerIds)
        assertEquals(1, updated.currentPlayerIndex)
        assertEquals(TurnPhase.AwaitingDraw, updated.turnPhase, "The next player continues the round by drawing.")
        assertEquals(
            expected = WinnerHand(WinnerHandPose.CONCEALED, WinnerHandAudience.EVERYONE),
            actual = updated.players[0].components[BuiltInPlayerComponents.WINNER_HAND],
        )
        assertNull(updated.players[1].components[BuiltInPlayerComponents.WINNER_HAND], "Only winners record how their hand is shown.")
    }

    /** 留在牌局中的贏家也記上規則回報的擺法，例如血流成河的贏家。 */
    @Test
    fun `applyTo records the winner hand on winners who stay in the round`() {
        val state = FakeTableStateFactory.create(players = fourPlayers, currentPlayerIndex = 0)
        val winnerHand = WinnerHand(WinnerHandPose.STANDING, WinnerHandAudience.OWNER)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = emptySet(),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
            revealsWinnerHands = false,
            winnerHand = winnerHand,
        )

        val updated = directive.applyTo(state, setOf(fourPlayers[0].id))

        assertEquals(emptySet(), updated.finishedPlayerIds)
        assertEquals(winnerHand, updated.players[0].components[BuiltInPlayerComponents.WINNER_HAND])
    }

    /** 沒有贏家或贏家不屬於這場對局時應拋出例外。 */
    @Test
    fun `applyTo rejects missing or unknown winners`() {
        val state = FakeTableStateFactory.create(players = fourPlayers, currentPlayerIndex = 0)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = emptySet(),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, emptySet()) }
        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(Uuid.random())) }
    }

    /** 已經標記過 finished 的玩家再次出現在 `newlyFinishedPlayerIds` 應拋出例外。 */
    @Test
    fun `applyTo rejects a player already finished`() {
        val state = FakeTableStateFactory.create(
            players = fourPlayers,
            currentPlayerIndex = 1,
            finishedPlayerIds = setOf(fourPlayers[0].id),
        )
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(fourPlayers[0].id),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(fourPlayers[0].id)) }
    }

    /** `newlyFinishedPlayerIds` 內含不屬於這場對局的玩家應拋出例外。 */
    @Test
    fun `applyTo rejects a player not on the table`() {
        val state = FakeTableStateFactory.create(players = fourPlayers, currentPlayerIndex = 0)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(Uuid.random()),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(fourPlayers[0].id)) }
    }

    /** 套用後若導致所有玩家皆 finished，應拋出例外——這種終止條件 resolver 應改回傳 EndRound。 */
    @Test
    fun `applyTo rejects marking every player as finished`() {
        val state = FakeTableStateFactory.create(
            players = fourPlayers,
            currentPlayerIndex = 0,
            finishedPlayerIds = setOf(fourPlayers[1].id, fourPlayers[2].id, fourPlayers[3].id),
        )
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(fourPlayers[0].id),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(fourPlayers[0].id)) }
    }

    /** `nextPlayerId` 若套用後仍是 finished（例如剛好是這次新標記的玩家）應拋出例外。 */
    @Test
    fun `applyTo rejects a nextPlayerId that would itself be finished`() {
        val state = FakeTableStateFactory.create(players = fourPlayers, currentPlayerIndex = 0)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(fourPlayers[1].id),
            nextPlayerId = fourPlayers[1].id,
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(fourPlayers[0].id)) }
    }

    /** `nextPlayerId` 若不屬於這場對局應拋出例外。 */
    @Test
    fun `applyTo rejects a nextPlayerId not on the table`() {
        val state = FakeTableStateFactory.create(players = fourPlayers, currentPlayerIndex = 0)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(fourPlayers[0].id),
            nextPlayerId = Uuid.random(),
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        assertFailsWith<IllegalArgumentException> { directive.applyTo(state, setOf(fourPlayers[0].id)) }
    }
}
