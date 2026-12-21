package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證規則登記的每種流局原因存檔後讀回同一種。 */
class ExhaustiveDrawReasonPersistenceTest {
    /** 每種原因各自登記存檔轉換，任何一種寫成別種都會改變讀回的流局結果。 */
    @Test
    fun `every exhaustive draw reason is restored as itself`() {
        val reasons = bundledPersistenceRegistries().exhaustiveDrawReasons
        listOf(
            RiichiExhaustiveDrawReason.Normal,
            RiichiExhaustiveDrawReason.KyuushuKyuuhai,
            RiichiExhaustiveDrawReason.SuufonRenda,
            RiichiExhaustiveDrawReason.SuukanNagare,
            RiichiExhaustiveDrawReason.SuuchaRiichi,
            RiichiExhaustiveDrawReason.SanchaHou,
            RiichiExhaustiveDrawReason.DoubleRonAbort,
            TaiwanExhaustiveDrawReason.Normal,
            TaiwanExhaustiveDrawReason.NoSupplementalTile,
            TaiwanExhaustiveDrawReason.FourKans,
            TaiwanExhaustiveDrawReason.FourWinds,
        ).forEach { reason -> assertEquals(reason, reasons.decode(reasons.encode(reason))) }
    }
}
