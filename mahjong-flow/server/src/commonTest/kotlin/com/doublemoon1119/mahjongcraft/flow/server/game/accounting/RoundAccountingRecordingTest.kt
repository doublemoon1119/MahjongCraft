package com.doublemoon1119.mahjongcraft.flow.server.game.accounting

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording.withActionPayments
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** [RoundAccountingRecording] 依先後記下本局的分數變化，並在本局結束時算出整局合計。 */
class RoundAccountingRecordingTest {
    private val players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }
    private val ids = players.map { it.id }

    /** 還沒有留到本局結束列出的胡牌時不記錄；第一筆留下的胡牌開始記錄，起點是它結算之前的分數。 */
    @Test
    fun `the accounting opens on the first kept win`() {
        val start = game(25, 25, 25, 25)
        val unkept = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))

        assertNull(RoundAccountingRecording.withContinuingWin(start, unkept, keptForRoundEnd = false, reasonIds = REASONS))

        val opened = RoundAccountingRecording.withContinuingWin(start, unkept, keptForRoundEnd = true, reasonIds = REASONS)

        assertEquals(ids.associateWith { 25 }, opened?.startScores)
        assertEquals(mapOf(ids[0] to 8L, ids[1] to -8L), opened?.changesByPlayerId)
    }

    /** 還沒開始記錄時，即時收付不記下。 */
    @Test
    fun `payments before the accounting opens are not recorded`() {
        val start = game(25, 25, 25, 25)

        assertSame(start, start.withActionPayments(listOf(kan(receiver = 2, payer = 3, amount = 2))))
    }

    /** 兩次胡牌之間的槓錢依先後列在合計中，收付加起來等於整局的分數變化。 */
    @Test
    fun `a payment between wins is listed in order`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val afterFirst = opened(first, scores = listOf(33, 17, 25, 25))
        val afterKan = afterFirst.withScores(33, 17, 27, 23).withActionPayments(listOf(kan(receiver = 2, payer = 3, amount = 2)))
        val final = win(before = listOf(33, 17, 27, 23), after = listOf(29, 13, 39, 19), winner = 2)

        val total = RoundAccountingRecording.totalAfterWin(afterKan.withScores(29, 13, 39, 19), final, REASONS)

        assertEquals(listOf(25, 25, 25, 25), total?.players?.map { it.previousScore })
        assertEquals(listOf(29, 13, 39, 19), total?.players?.map { it.currentScore })
        assertEquals(
            expected = listOf(
                listOf(reason(WIN, 8), reason(SELF_DRAWN_ON, -4)),
                listOf(reason(SELF_DRAWN_ON, -8), reason(SELF_DRAWN_ON, -4)),
                listOf(reason(KAN, 2), reason(WIN, 12)),
                listOf(reason(KAN, -2), reason(SELF_DRAWN_ON, -4)),
            ),
            actual = total?.players?.map { it.lines },
        )
    }

    /** 開始記錄後，沒留到本局結束列出的胡牌也記下；榮和時沒列出的支出補成放槍。 */
    @Test
    fun `an unkept win after opening is recorded with its own change`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val second = win(before = listOf(33, 17, 25, 25), after = listOf(37, 13, 25, 25)).copy(isTsumo = false)
        val afterFirst = opened(first, scores = listOf(33, 17, 25, 25)).withScores(37, 13, 25, 25)
        val accounting = RoundAccountingRecording.withContinuingWin(afterFirst, second, keptForRoundEnd = false, reasonIds = REASONS)
        val final = win(before = listOf(37, 13, 25, 25), after = listOf(37, 13, 31, 19), winner = 2).copy(isTsumo = false)

        val total = RoundAccountingRecording.totalAfterWin(afterFirst.copy(roundAccounting = accounting).withScores(37, 13, 31, 19), final, REASONS)

        assertEquals(listOf(reason(WIN, 8), reason(WIN, 4)), total?.players?.get(0)?.lines)
        assertEquals(listOf(reason(SELF_DRAWN_ON, -8), reason(DEAL_IN, -4)), total?.players?.get(1)?.lines)
        // 只有一筆和牌的玩家不列收付，只列分數變化。
        assertEquals(emptyList(), total?.players?.get(2)?.lines)
    }

    /** 以流局結束時，流局沒有逐筆收付、分數又有變化的玩家只列分數變化。 */
    @Test
    fun `a draw after wins lists only the explained players`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val ended = opened(first, scores = listOf(33, 17, 25, 25)).withScores(33, 21, 23, 23)

        val total = RoundAccountingRecording.totalAfterRoundEnd(
            game = ended,
            lines = mapOf(ids[1] to listOf(reason(CHECK, 4)), ids[2] to listOf(reason(CHECK, -2))),
            reasonIds = REASONS,
        )

        assertEquals(
            expected = listOf(
                emptyList(),
                listOf(reason(SELF_DRAWN_ON, -8), reason(CHECK, 4)),
                listOf(reason(CHECK, -2)),
                emptyList(),
            ),
            actual = total?.players?.map { it.lines },
        )
        assertEquals(listOf(25, 25, 25, 25), total?.players?.map { it.previousScore })
    }

    /** 流局之前沒記下的分數變化不會被流局自己的收付蓋過，即使兩者剛好抵銷。 */
    @Test
    fun `a draw line does not cover an earlier unrecorded change`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        // 流局前第三位玩家有 5 點沒有經過紀錄；流局本身有沒逐筆列出的 -5，另列一筆 +10，全局加起來剛好對得上。
        val beforeDraw = listOf(33, 17, 30, 20)
        val ended = opened(first, scores = listOf(33, 17, 25, 25)).withScores(33, 17, 35, 15)

        val total = RoundAccountingRecording.totalAfterRoundEnd(
            game = ended,
            lines = mapOf(ids[2] to listOf(reason(CHECK, 10)), ids[3] to listOf(reason(CHECK, -10))),
            reasonIds = REASONS,
            scoresBeforeEnd = ids.zip(beforeDraw).toMap(),
        )

        assertEquals(emptyList(), total?.players?.get(2)?.lines)
        assertEquals(emptyList(), total?.players?.get(3)?.lines)
    }

    /** 和中途流局同一筆寫入的收付先記下，流局的基準已含這筆收付，合計只算一次。 */
    @Test
    fun `a payment in the same write as an abortive draw is counted once`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val ended = opened(first, scores = listOf(33, 17, 25, 25))
            .withScores(33, 17, 26, 24)
            .withActionPayments(listOf(kan(receiver = 2, payer = 3, amount = 1)))

        val total = RoundAccountingRecording.totalAfterRoundEnd(ended, emptyMap(), REASONS)

        assertEquals(listOf(reason(KAN, 1)), total?.players?.get(2)?.lines)
        assertEquals(listOf(reason(KAN, -1)), total?.players?.get(3)?.lines)
    }

    /** 沒有記下的分數變化讓合計對不上，這位玩家只列分數變化。 */
    @Test
    fun `an unrecorded change leaves the player without lines`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        // 第三、四位玩家之間有 2 點沒有經過紀錄。
        val final = win(before = listOf(33, 17, 27, 23), after = listOf(41, 13, 23, 19))
        val ended = opened(first, scores = listOf(33, 17, 25, 25)).withScores(41, 13, 23, 19)

        val total = RoundAccountingRecording.totalAfterWin(ended, final, REASONS)

        assertEquals(emptyList(), total?.players?.get(2)?.lines)
        assertEquals(emptyList(), total?.players?.get(3)?.lines)
        assertEquals(listOf(reason(WIN, 8), reason(WIN, 8)), total?.players?.get(0)?.lines)
    }

    /** 某一筆沒有完整說明的玩家，之後即使另一筆剛好補平，也只列分數變化。 */
    @Test
    fun `cancelling gaps do not restore the lines`() {
        val first = win(before = listOf(25, 25, 25, 25), after = listOf(33, 17, 25, 25))
        val accounting = RoundAccountingRecording.withContinuingWin(game(25, 25, 25, 25), first, keptForRoundEnd = true, reasonIds = REASONS)!!
            .append(scoreChanges = mapOf(ids[2] to 2L, ids[3] to -2L), lines = emptyMap())
            .append(scoreChanges = mapOf(ids[2] to -2L, ids[3] to 2L), lines = mapOf(ids[2] to listOf(reason(KAN, 0)), ids[3] to listOf(reason(KAN, 0))))

        val total = accounting.total(ids, ids.zip(listOf(33, 17, 25, 25)).toMap(), REASONS.winPayments)

        assertEquals(setOf(ids[2], ids[3]), accounting.unexplainedPlayerIds)
        assertEquals(emptyList(), total.players[2].lines)
        assertEquals(emptyList(), total.players[3].lines)
    }

    /** 有整局合計時，結束本局的寫入記下一筆整局合計的牌譜事實；沒有時不記。 */
    @Test
    fun `the round total is recorded in history`() {
        val total = RoundTotal(listOf(RoundTotalPlayer(ids[0], 25, 25, emptyList())))
        val summary = summary(scores = mapOf(ids[0] to 25), roundTotal = null)

        assertEquals(emptyList(), RoundAccountingRecording.totalHistoryDrafts(summary))
        assertEquals(
            expected = listOf(HistoryFact.RoundTotalSettled(outcomeId = "test:draw", total = total)),
            actual = RoundAccountingRecording.totalHistoryDrafts(summary.copy(roundTotal = total)).map { it.fact },
        )
    }

    /**
     * 第一筆胡牌留到本局結束列出後的對局。
     *
     * @param first 第一筆胡牌結算。
     * @param scores 胡牌之後各座位的分數。
     * @return 開始記錄的對局。
     */
    private fun opened(first: WinSettlementPresentationRequest, scores: List<Int>): Game {
        val start = game(*first.ranking.players.map { it.previousScore }.toIntArray())
        val accounting = RoundAccountingRecording.withContinuingWin(start, first, keptForRoundEnd = true, reasonIds = REASONS)
        return start.copy(roundAccounting = accounting).withScores(*scores.toIntArray())
    }

    /**
     * 各座位分數如指定的對局。
     *
     * @param scores 各座位的分數。
     * @return 對局。
     */
    private fun game(vararg scores: Int): Game = Game(
        tableState = FakeTableStateFactory.create(players = players),
        flowConfig = GameFlowConfig(),
    ).withScores(*scores)

    /**
     * 改成指定的各座位分數。
     *
     * @param scores 各座位的分數。
     * @return 對局。
     */
    private fun Game.withScores(vararg scores: Int): Game = copy(
        tableState = tableState.copy(players = tableState.players.mapIndexed { seat, player -> player.copy(score = scores[seat]) }),
    )

    /**
     * 一筆槓的即時收付。
     *
     * @param receiver 收款的座位。
     * @param payer 付款的座位。
     * @param amount 金額。
     * @return 即時收付。
     */
    private fun kan(receiver: Int, payer: Int, amount: Int) = AppliedActionScoring(
        actorPlayerId = ids[receiver],
        action = GameAction.Draw,
        reasonId = KAN,
        scoreDeltas = mapOf(ids[receiver] to amount, ids[payer] to -amount),
        potDeposit = 0,
    )

    /**
     * 一筆胡牌結算，名次依座位。
     *
     * @param before 結算前各座位的分數。
     * @param after 結算後各座位的分數。
     * @param winner 贏家的座位。
     * @return 胡牌結算。
     */
    private fun win(before: List<Int>, after: List<Int>, winner: Int = 0) = WinSettlementPresentationRequest(
        outcomeId = "test:win",
        ruleModuleId = "test:rule",
        isTsumo = true,
        winners = listOf(
            element = WinSettlementWinnerPresentation(
                playerId = ids[winner],
                seatIndex = winner,
                responsiblePlayerId = null,
                totalScore = 0,
                standingTileIds = emptyList(),
                melds = emptyList(),
                winningTileId = null,
                detailFields = emptyList(),
            ),
        ),
        ranking = ScoreRankingPresentation(
            players = ids.mapIndexed { seat, id ->
                ScoreRankingPlayer(
                    playerId = id,
                    seatIndex = seat,
                    isAi = false,
                    previousScore = before[seat],
                    currentScore = after[seat],
                    previousRank = seat + 1,
                    currentRank = seat + 1,
                )
            },
        ),
    )

    /**
     * 流局的結算摘要。
     *
     * @param scores 結算後的分數。
     * @param roundTotal 整局合計。
     * @return 結算摘要。
     */
    private fun summary(scores: Map<Uuid, Int>, roundTotal: RoundTotal?) = RoundCompletionSummary(
        outcomeId = "test:draw",
        classification = RoundCompletionClassification.ABORTIVE_DRAW,
        beneficiaryPlayerIds = emptySet(),
        transitionDirective = RoundTransitionDirective.RepeatDealer,
        settledScoresByPlayerId = scores,
        nextComboCountOverride = null,
        roundTotal = roundTotal,
    )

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
