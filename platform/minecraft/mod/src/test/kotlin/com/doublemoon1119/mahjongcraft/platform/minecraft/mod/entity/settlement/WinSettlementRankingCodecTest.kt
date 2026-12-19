package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證胡牌結算排名欄位的字串編碼。 */
class WinSettlementRankingCodecTest {
    /** 含多筆收付與沒有收付的列都能原樣讀回。 */
    @Test
    fun `round trips rankings with and without payment reasons`() {
        val rankings = listOf(
            snapshot(
                playerId = "a",
                paymentReasons = listOf(
                    SettlementPaymentReasonSnapshot("mahjongcraft:win_payment", 7000),
                    SettlementPaymentReasonSnapshot("mahjongcraft:stick_pot_payment", 1000),
                ),
            ),
            snapshot(playerId = "b", paymentReasons = listOf(SettlementPaymentReasonSnapshot("mahjongcraft:pao", -8000))),
            snapshot(playerId = "c", paymentReasons = emptyList()),
        )

        assertEquals(rankings, WinSettlementRankingCodec.decode(WinSettlementRankingCodec.encode(rankings)))
    }

    /** 欄位數不符或數字格式錯誤的列直接略過，其餘列照常讀回。 */
    @Test
    fun `skips malformed rows`() {
        val valid = WinSettlementRankingCodec.encode(listOf(snapshot(playerId = "a", paymentReasons = emptyList())))
        val encoded = listOf(
            valid,
            listOf("b", "1", "0").joinToString(WinSettlementRankingCodec.FIELD_SEPARATOR.toString()),
            listOf("c", "x", "0", "1", "2", "3", "4", "").joinToString(WinSettlementRankingCodec.FIELD_SEPARATOR.toString()),
            listOf("d", "1", "0", "1", "2", "3", "4", "mahjongcraft:pao").joinToString(WinSettlementRankingCodec.FIELD_SEPARATOR.toString()),
        ).joinToString(WinSettlementRankingCodec.ROW_SEPARATOR.toString())

        assertEquals(listOf("a"), WinSettlementRankingCodec.decode(encoded).map { it.playerId })
    }

    /**
     * 建立測試用的排名列。
     *
     * @param playerId 玩家識別碼。
     * @param paymentReasons 逐筆收付。
     * @return 使用固定分數與名次的排名列。
     */
    private fun snapshot(
        playerId: String,
        paymentReasons: List<SettlementPaymentReasonSnapshot>,
    ) = WinSettlementRankingSnapshot(
        playerId = playerId,
        seatIndex = 1,
        isAi = true,
        previousScore = 25000,
        currentScore = 33000,
        previousRank = 2,
        currentRank = 1,
        paymentReasons = paymentReasons,
    )
}
