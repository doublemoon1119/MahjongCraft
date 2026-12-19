package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** [RoundEndScoreTotal] 把本局多筆結算合成一面排行。 */
class RoundEndScoreTotalTest {
    private val players = List(4) { Uuid.random() }

    /** 沒有較早的胡牌時原樣回傳。 */
    @Test
    fun `a single win stays as it is`() {
        val final = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))

        val (earlier, total) = RoundEndScoreTotal.ofWins(emptyList(), final, REASONS)

        assertEquals(emptyList(), earlier)
        assertSame(final, total)
    }

    /** 較早的胡牌只列贏家詳情；最後一筆的排行從本局開始算，收付依先後接起，補回只有和牌或被自摸一筆而沒列的玩家。 */
    @Test
    fun `wins add up from the start of the round`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(29, 13, 37, 21))

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(first), second, REASONS)

        assertEquals(listOf(first.copy(includesScoreRanking = false, winnerTotal = 2)), earlier)
        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
        assertEquals(listOf(29, 13, 37, 21), total.ranking.players.map { it.currentScore })
        assertEquals(listOf(1, 2, 3, 4), total.ranking.players.map { it.previousRank })
        assertEquals(
            expected = mapOf(
                players[0] to listOf(reason(WIN, 8), reason(SELF_DRAWN_ON, -4)),
                players[1] to listOf(reason(SELF_DRAWN_ON, -8), reason(SELF_DRAWN_ON, -4)),
            ),
            actual = total.paymentReasonsByPlayerId,
        )
    }

    /** 兩次胡牌之間有即時收付（例如槓）時，收付加起來不等於合計分數變化的玩家只列分數變化，不列收付。 */
    @Test
    fun `a payment between wins leaves the affected players without lines`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        // 兩次胡牌之間第三位玩家收了第四位玩家 2 點的槓錢。
        val second = win(before = listOf(33, 17, 27, 23), after = listOf(29, 13, 39, 19))

        val (_, total) = RoundEndScoreTotal.ofWins(listOf(first), second, REASONS)

        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
        assertEquals(listOf(29, 13, 39, 19), total.ranking.players.map { it.currentScore })
        assertEquals(setOf(players[0], players[1]), total.paymentReasonsByPlayerId.keys)
    }

    /** 榮和時沒列出的支出補成放槍。 */
    @Test
    fun `an unlisted ron payment is a deal-in`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25)).copy(isTsumo = false)
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(37, 13, 25, 25)).copy(isTsumo = false)

        val (_, total) = RoundEndScoreTotal.ofWins(listOf(first), second, REASONS)

        assertEquals(listOf(reason(DEAL_IN, -8), reason(DEAL_IN, -4)), total.paymentReasonsByPlayerId[players[1]])
    }

    /** 列出的其他原因照順序保留，與補回的和牌一筆交錯。 */
    @Test
    fun `listed reasons keep their order`() {
        val first = win(
            before = listOf(25, 25, 25, 25),
            after = listOf(35, 15, 25, 25),
            reasons = mapOf(players[0] to listOf(reason(WIN, 8), reason(KAN, 2)), players[1] to listOf(reason(WIN, -8), reason(KAN, -2))),
        )
        val second = win(before = listOf(35, 15, 25, 25), after = listOf(41, 15, 25, 19))

        val (_, total) = RoundEndScoreTotal.ofWins(listOf(first), second, REASONS)

        assertEquals(listOf(reason(WIN, 8), reason(KAN, 2), reason(WIN, 6)), total.paymentReasonsByPlayerId[players[0]])
        assertEquals(listOf(reason(WIN, -8), reason(KAN, -2)), total.paymentReasonsByPlayerId[players[1]])
        assertEquals(null, total.paymentReasonsByPlayerId[players[3]])
    }

    /** 沒有贏家詳情可列的較早胡牌不再單獨顯示，分數照樣算進合計。 */
    @Test
    fun `an earlier win without details is only counted`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25)).copy(includesWinnerDetails = false)
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(29, 13, 37, 21))

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(first), second, REASONS)

        assertEquals(emptyList(), earlier)
        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
    }

    /** 有列出詳情的贏家依序接續編號；沒有詳情的較早胡牌不佔編號。 */
    @Test
    fun `listed winners are numbered in order`() {
        val hidden = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25)).copy(includesWinnerDetails = false)
        val first = win(before = listOf(33, 17, 25, 25), after = listOf(41, 9, 25, 25))
        val second = win(before = listOf(41, 9, 25, 25), after = listOf(37, 5, 37, 21))

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(hidden, first), second, REASONS)

        assertEquals(listOf(1 to 2), earlier.map { it.firstWinnerPosition to it.winnerTotal })
        assertEquals(2 to 2, total.firstWinnerPosition to total.winnerTotal)
    }

    /** 流局前有人胡牌時，流局排行從本局開始算；流局有變化卻沒有逐筆資料的玩家不列收付。 */
    @Test
    fun `a draw after wins adds up the round`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val draw = draw(
            before = listOf(33, 17, 25, 25),
            after = listOf(33, 21, 23, 23),
            reasons = mapOf(players[1] to listOf(reason(CHECK, 4)), players[2] to listOf(reason(CHECK, -2))),
        )

        val total = RoundEndScoreTotal.ofDraw(draw.copy(earlierWinSettlements = listOf(first)), REASONS)

        assertEquals(listOf(first.copy(includesScoreRanking = false)), total.earlierWinSettlements)
        assertEquals(listOf(25, 25, 25, 25), total.players.map { it.ranking.previousScore })
        assertEquals(listOf(33, 21, 23, 23), total.players.map { it.ranking.currentScore })
        assertEquals(
            expected = listOf(
                emptyList(),
                listOf(reason(SELF_DRAWN_ON, -8), reason(CHECK, 4)),
                listOf(reason(CHECK, -2)),
                emptyList(),
            ),
            actual = total.players.map { it.paymentReasons },
        )
    }

    /**
     * 建立一筆胡牌結算，名次依座位。
     *
     * @param before 結算前各座位的分數。
     * @param after 結算後各座位的分數。
     * @param reasons 逐筆列出的收付。
     * @return 胡牌結算。
     */
    private fun win(before: List<Int>, after: List<Int>, reasons: Map<Uuid, List<SettlementPaymentReason>> = emptyMap()) = WinSettlementPresentationRequest(
        outcomeId = "test:win",
        ruleModuleId = "test:rule",
        isTsumo = true,
        winners = listOf(
            element = WinSettlementWinnerPresentation(
                playerId = players[0],
                seatIndex = 0,
                responsiblePlayerId = null,
                totalScore = 0,
                standingTileIds = emptyList(),
                melds = emptyList(),
                winningTileId = null,
                detailFields = emptyList(),
            ),
        ),
        ranking = ScoreRankingPresentation(ranking(before, after)),
        paymentReasonsByPlayerId = reasons,
    )

    /**
     * 建立一筆流局結算。
     *
     * @param before 結算前各座位的分數。
     * @param after 結算後各座位的分數。
     * @param reasons 逐筆列出的收付。
     * @return 流局結算。
     */
    private fun draw(before: List<Int>, after: List<Int>, reasons: Map<Uuid, List<SettlementPaymentReason>>) = ExhaustiveDrawSettlementPresentationRequest(
        reasonId = "test:draw",
        afterWins = true,
        earlierWinSettlements = emptyList(),
        players = ranking(before, after).map { ranked ->
            ExhaustiveDrawSettlementPlayerPresentation(
                ranking = ranked,
                seatWind = Wind.EAST,
                handTileIds = emptyList(),
                drawnTileId = null,
                handDisclosure = ExhaustiveDrawHandDisclosure.CONCEALED,
                revealedHandTileIds = emptyList(),
                waitingTiles = emptyList(),
                statusId = null,
                paymentReasons = reasons[ranked.playerId].orEmpty(),
            )
        },
    )

    /**
     * 排行玩家，名次依座位。
     *
     * @param before 結算前各座位的分數。
     * @param after 結算後各座位的分數。
     * @return 排行玩家。
     */
    private fun ranking(before: List<Int>, after: List<Int>) = players.mapIndexed { seat, id ->
        ScoreRankingPlayer(
            playerId = id,
            seatIndex = seat,
            isAi = false,
            previousScore = before[seat],
            currentScore = after[seat],
            previousRank = seat + 1,
            currentRank = seat + 1,
        )
    }

    /**
     * 一筆收付。
     *
     * @param reasonId 原因。
     * @param amount 金額。
     * @return 收付。
     */
    private fun reason(reasonId: String, amount: Int) = SettlementPaymentReason(reasonId, amount)

    private companion object {
        const val WIN = "test:win_payment"
        const val KAN = "test:kan_payment"
        const val CHECK = "test:check_payment"
        const val DEAL_IN = "test:deal_in_payment"
        const val SELF_DRAWN_ON = "test:self_drawn_on_payment"
        val REASONS = SettlementPaymentReasonIds(win = WIN, dealIn = DEAL_IN, selfDrawnOn = SELF_DRAWN_ON)
    }
}
