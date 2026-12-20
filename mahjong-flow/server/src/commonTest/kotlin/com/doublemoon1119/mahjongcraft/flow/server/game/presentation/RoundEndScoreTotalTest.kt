package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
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

        val (earlier, total) = RoundEndScoreTotal.ofWins(emptyList(), final, null)

        assertEquals(emptyList(), earlier)
        assertSame(final, total)
    }

    /** 較早的胡牌只列贏家詳情；最後一筆的排行從本局開始算，收付取記下的整局合計。 */
    @Test
    fun `wins add up from the start of the round`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val second = win(before = listOf(33, 17, 27, 23), after = listOf(29, 13, 39, 19))
        val lines = listOf(
            listOf(reason(WIN, 8), reason(SELF_DRAWN_ON, -4)),
            listOf(reason(SELF_DRAWN_ON, -8), reason(SELF_DRAWN_ON, -4)),
            listOf(reason(KAN, 2), reason(WIN, 12)),
            emptyList(),
        )

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(first), second, roundTotal(after = listOf(29, 13, 39, 19), lines = lines))

        assertEquals(listOf(first.copy(includesScoreRanking = false, winnerTotal = 2)), earlier)
        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
        assertEquals(listOf(29, 13, 39, 19), total.ranking.players.map { it.currentScore })
        assertEquals(listOf(1, 2, 3, 4), total.ranking.players.map { it.previousRank })
        assertEquals(players.take(3).zip(lines.take(3)).toMap(), total.paymentReasonsByPlayerId)
    }

    /** 沒有整局合計時只列分數變化。 */
    @Test
    fun `a missing total lists only the score changes`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(29, 13, 37, 21))

        val (_, total) = RoundEndScoreTotal.ofWins(listOf(first), second, null)

        assertEquals(emptyMap(), total.paymentReasonsByPlayerId)
        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
    }

    /** 沒有贏家詳情可列的較早胡牌不再單獨顯示，分數照樣算進合計。 */
    @Test
    fun `an earlier win without details is only counted`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25)).copy(includesWinnerDetails = false)
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(29, 13, 37, 21))

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(first), second, null)

        assertEquals(emptyList(), earlier)
        assertEquals(listOf(25, 25, 25, 25), total.ranking.players.map { it.previousScore })
    }

    /** 有列出詳情的贏家依序接續編號；沒有詳情的較早胡牌不佔編號。 */
    @Test
    fun `listed winners are numbered in order`() {
        val hidden = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25)).copy(includesWinnerDetails = false)
        val first = win(before = listOf(33, 17, 25, 25), after = listOf(41, 9, 25, 25))
        val second = win(before = listOf(41, 9, 25, 25), after = listOf(37, 5, 37, 21))

        val (earlier, total) = RoundEndScoreTotal.ofWins(listOf(hidden, first), second, null)

        assertEquals(listOf(1 to 2), earlier.map { it.firstWinnerPosition to it.winnerTotal })
        assertEquals(2 to 2, total.firstWinnerPosition to total.winnerTotal)
    }

    /** 流局前有人胡牌時，流局排行從本局開始算，收付取記下的整局合計。 */
    @Test
    fun `a draw after wins adds up the round`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val draw = draw(
            before = listOf(33, 17, 25, 25),
            after = listOf(33, 21, 23, 23),
            reasons = mapOf(players[1] to listOf(reason(CHECK, 4)), players[2] to listOf(reason(CHECK, -2))),
        )
        val lines = listOf(emptyList(), listOf(reason(SELF_DRAWN_ON, -8), reason(CHECK, 4)), listOf(reason(CHECK, -2)), emptyList())

        val total = RoundEndScoreTotal.ofDraw(draw.copy(earlierWinSettlements = listOf(first)), roundTotal(after = listOf(33, 21, 23, 23), lines = lines))

        assertEquals(listOf(first.copy(includesScoreRanking = false)), total.earlierWinSettlements)
        assertEquals(listOf(25, 25, 25, 25), total.players.map { it.ranking.previousScore })
        assertEquals(listOf(33, 21, 23, 23), total.players.map { it.ranking.currentScore })
        assertEquals(lines, total.players.map { it.paymentReasons })
    }

    /**
     * 從每人 25 分開始的整局合計。
     *
     * @param after 本局結束時各座位的分數。
     * @param lines 各座位的收付。
     * @return 整局合計。
     */
    private fun roundTotal(after: List<Int>, lines: List<List<SettlementPaymentReason>>) = RoundTotal(
        players = players.mapIndexed { seat, id -> RoundTotalPlayer(id, previousScore = 25, currentScore = after[seat], lines = lines[seat]) },
    )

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
        const val SELF_DRAWN_ON = "test:self_drawn_on_payment"
    }
}
