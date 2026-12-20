package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPaymentReasonSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證胡牌結算面板的排名列只在完整面板列出收付明細。 */
class WinSettlementRankingSnapshotsTest {
    private val winner = Uuid.random()
    private val payer = Uuid.random()

    /** 完整面板依原因列出每位玩家的收付。 */
    @Test
    fun `a full panel lists the payment breakdown`() {
        val rankings = winSettlementRankingSnapshots(request(includesWinnerDetails = true))

        assertEquals(listOf(SettlementPaymentReasonSnapshot("test:win", 8)), rankings.single { it.playerId == winner.toString() }.paymentReasons)
        assertEquals(listOf(SettlementPaymentReasonSnapshot("test:win", -8)), rankings.single { it.playerId == payer.toString() }.paymentReasons)
    }

    /** 只列分數變化的精簡面板（例如中途胡牌）不列明細。 */
    @Test
    fun `a score-only panel lists no breakdown`() {
        val rankings = winSettlementRankingSnapshots(request(includesWinnerDetails = false))

        assertEquals(listOf(8, -8), rankings.map { it.currentScore - it.previousScore })
        assertEquals(listOf(emptyList(), emptyList()), rankings.map { it.paymentReasons })
    }

    /**
     * 建立贏家收 8、付款者付 8 的請求。
     *
     * @param includesWinnerDetails 是否為完整面板。
     * @return 胡牌結算呈現請求。
     */
    private fun request(includesWinnerDetails: Boolean) = WinSettlementPresentationRequest(
        outcomeId = "test:ron",
        ruleModuleId = "test:rule",
        isTsumo = false,
        winners = listOf(
            element = WinSettlementWinnerPresentation(
                playerId = winner,
                seatIndex = 0,
                responsiblePlayerId = payer,
                totalScore = 8,
                standingTileIds = emptyList(),
                melds = emptyList(),
                winningTileId = null,
                detailFields = emptyList(),
            ),
        ),
        ranking = ScoreRankingPresentation(
            players = listOf(
                ScoreRankingPlayer(winner, 0, false, 10, 18, 2, 1),
                ScoreRankingPlayer(payer, 1, true, 12, 4, 1, 2),
            ),
        ),
        includesWinnerDetails = includesWinnerDetails,
        paymentReasonsByPlayerId = mapOf(
            winner to listOf(SettlementPaymentReason("test:win", 8)),
            payer to listOf(SettlementPaymentReason("test:win", -8)),
        ),
    )
}
