package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayReadLimits
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 以正式編碼器編出的牌譜驗證讀出的事實：打牌的行動者與交易座標、本局完成的分類與分數、整場完成的分數。 */
class AutotestReplayFactsTest {
    /** 讀出的交易座標與整理後牌譜的交易順序相同，打牌對到行動者的座位，兩組分數分開。 */
    @Test
    fun `facts carry seats, coordinates and both score sets`() {
        val hand = AutotestReplayTestDocuments.encodeHand(discardSeat = 2)

        val facts = AutotestReplayFacts.read(hand.encoded.document, hand.encoded.matchId)

        assertEquals(hand.players, facts.playerIds)
        assertEquals(1, facts.roundCount)
        assertEquals(AutotestReplayNormalizer.write(hand.encoded.document, hand.encoded.matchId, StringBuilder(), Long.MAX_VALUE).transactionCount, facts.transactionCount)
        assertEquals(listOf(AutotestReplayFacts.Discard(transaction = 1, seat = 2)), facts.discards)
        assertEquals(
            expected = listOf(AutotestReplayFacts.RoundCompletion(transaction = 2, round = 0, classification = AutotestReplayFacts.EXHAUSTIVE_DRAW, settledScores = hand.bySeat(hand.settledScores))),
            actual = facts.roundCompletions,
        )
        assertEquals(listOf(AutotestReplayFacts.MatchCompletion(transaction = 2, finalScores = hand.bySeat(hand.finalScores))), facts.matchCompletions)
        assertEquals(0, facts.abortCount)
    }

    /** 和牌結束的一局讀出和牌的分類，不會被當成流局。 */
    @Test
    fun `a win is not read as an exhaustive draw`() {
        val hand = AutotestReplayTestDocuments.encodeHand(classification = RoundCompletionClassification.WIN)

        val facts = AutotestReplayFacts.read(hand.encoded.document, hand.encoded.matchId)

        assertEquals(listOf(RoundCompletionClassification.WIN.name), facts.roundCompletions.map { it.classification })
    }

    /** 牌譜屬於別的對局，或讀取超過資源上限時拒絕。 */
    @Test
    fun `another match or a read beyond the limits is rejected`() {
        val hand = AutotestReplayTestDocuments.encodeHand()

        assertFailsWith<IllegalArgumentException> { AutotestReplayFacts.read(hand.encoded.document, Uuid.random()) }
        assertFailsWith<IllegalArgumentException> { AutotestReplayFacts.read(hand.encoded.document, hand.encoded.matchId, ReplayReadLimits(maxTransactionsPerRound = 1)) }
    }
}
