package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [MatchSettlementPresentationRequest.of] 的測試。 */
class MatchSettlementPresentationRequestTest {
    /** 玩家依座位順序，AI、分數與名次取自終局結果，起始座位取自桌況。 */
    @Test
    fun `request follows the seats and takes scores and ranks from the final result`() {
        val ids = List(3) { Uuid.random() }
        val players = ids.map { id -> FakeMahjongPlayerFactory.create(id = id) }
        val base = Game(tableState = FakeTableStateFactory.create(players = players), flowConfig = GameFlowConfig())
        val game = base.copy(
            isMatchOver = true,
            matchResult = MatchResult(
                matchId = base.matchId,
                players = listOf(
                    MatchResultPlayer(playerId = ids[2], isAi = true, finalScore = 41_000, rank = 1),
                    MatchResultPlayer(playerId = ids[0], isAi = false, finalScore = 30_000, rank = 2),
                    MatchResultPlayer(playerId = ids[1], isAi = false, finalScore = 29_000, rank = 3),
                ),
            ),
        )

        val request = MatchSettlementPresentationRequest.of(game, "mahjongcraft:riichi")
        val initial = game.tableState.players.map { it.initialSeatIndex }

        assertEquals("mahjongcraft:riichi", request.ruleModuleId)
        assertEquals(
            expected = listOf(
                MatchSettlementPlayerPresentation(ids[0], seatIndex = 0, isAi = false, initialSeatIndex = initial[0], finalScore = 30_000, finalRank = 2),
                MatchSettlementPlayerPresentation(ids[1], seatIndex = 1, isAi = false, initialSeatIndex = initial[1], finalScore = 29_000, finalRank = 3),
                MatchSettlementPlayerPresentation(ids[2], seatIndex = 2, isAi = true, initialSeatIndex = initial[2], finalScore = 41_000, finalRank = 1),
            ),
            actual = request.players,
        )
    }

    /** 沒有終局結果的對局不能產生請求。 */
    @Test
    fun `a game without a final result is rejected`() {
        val game = Game(tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())), flowConfig = GameFlowConfig())

        assertFailsWith<IllegalArgumentException> { MatchSettlementPresentationRequest.of(game, "mahjongcraft:riichi") }
    }
}
