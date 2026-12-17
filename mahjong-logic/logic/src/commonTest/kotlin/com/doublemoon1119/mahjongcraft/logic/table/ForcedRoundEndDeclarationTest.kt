package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 強制結束本局的參數宣告、驗證與內建規則的換算。 */
class ForcedRoundEndDeclarationTest {
    private val state = FakeRiichiTableStateFactory.create()

    /** 參數名稱與可選名稱必須是小寫英文字母開頭的識別字，可選名稱不能是空的或重複，整數範圍不能是空範圍。 */
    @Test
    fun `parameter descriptors reject invalid names, choices and ranges`() {
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameter("Dealer", ForcedRoundEndParameters.DEALER.values) }
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameter("1st", ForcedRoundEndParameters.DEALER.values) }
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameter("", ForcedRoundEndParameters.DEALER.values) }
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameterValues.Choices(emptyList()) }
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameterValues.Choices(listOf("pass", "pass")) }
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameterValues.Choices(listOf("Pass")) }
        val source = mutableListOf("pass", "repeat")
        val choices = ForcedRoundEndParameterValues.Choices(source)
        source.clear()
        assertEquals(listOf("pass", "repeat"), choices.tokens)
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndParameterValues.WholeNumber(IntRange.EMPTY) }
    }

    /** 同一份宣告中的參數名稱不能重複。 */
    @Test
    fun `declarations with duplicate keys are rejected`() {
        val duplicated = object : ForcedRoundEndDeclaration {
            override val parameters = listOf(ForcedRoundEndParameters.DEALER, ForcedRoundEndParameters.DEALER)

            override fun resolve(tableState: TableState, values: Map<String, ForcedRoundEndValue>) = error("Not resolved")
        }

        assertFailsWith<IllegalArgumentException> { duplicated.validatedParameters() }
        assertFailsWith<IllegalArgumentException> { duplicated.invalidValue(emptyMap()) }
    }

    /** 寫出的參數必須是宣告過的名稱，值的型別與範圍也必須相符。 */
    @Test
    fun `written values must match the declared parameters`() {
        val declaration = DealerAndComboForcedRoundEndDeclaration

        assertNull(declaration.invalidValue(emptyMap()))
        assertNull(declaration.invalidValue(mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(99))))
        assertNotNull(declaration.invalidValue(mapOf("seat" to ForcedRoundEndValue.Choice("pass"))))
        assertNotNull(declaration.invalidValue(mapOf("dealer" to ForcedRoundEndValue.Choice("stay"))))
        assertNotNull(declaration.invalidValue(mapOf("dealer" to ForcedRoundEndValue.WholeNumber(1))))
        assertNotNull(declaration.invalidValue(mapOf("combo" to ForcedRoundEndValue.WholeNumber(100))))
        assertNotNull(declaration.invalidValue(mapOf("combo" to ForcedRoundEndValue.Choice("pass"))))
        assertNotNull(DealerForcedRoundEndDeclaration.invalidValue(mapOf("combo" to ForcedRoundEndValue.WholeNumber(1))))
    }

    /** 只決定莊家的宣告：預設過莊，寫 repeat 時連莊，連莊次數一律交給換局政策。 */
    @Test
    fun `dealer declaration resolves the dealer and leaves the combo to the progression policy`() {
        assertEquals(
            expected = ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassToNextSeat, nextComboCount = null),
            actual = DealerForcedRoundEndDeclaration.resolve(state, emptyMap()),
        )
        assertEquals(
            expected = ForcedRoundEndResolution.Accepted(RoundTransitionDirective.RepeatDealer, nextComboCount = null),
            actual = DealerForcedRoundEndDeclaration.resolve(state, mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"))),
        )
    }

    /** 莊家與連莊次數的宣告：寫出的次數原樣帶到下一局，沒寫時為 null。 */
    @Test
    fun `dealer and combo declaration carries an explicit combo count only`() {
        assertEquals(
            expected = ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassToNextSeat, nextComboCount = null),
            actual = DealerAndComboForcedRoundEndDeclaration.resolve(state, mapOf("dealer" to ForcedRoundEndValue.Choice("pass"))),
        )
        assertEquals(
            expected = ForcedRoundEndResolution.Accepted(RoundTransitionDirective.RepeatDealer, nextComboCount = 0),
            actual = DealerAndComboForcedRoundEndDeclaration.resolve(
                tableState = state,
                values = mapOf("dealer" to ForcedRoundEndValue.Choice("repeat"), "combo" to ForcedRoundEndValue.WholeNumber(0)),
            ),
        )
    }

    /** 接受的連莊次數必須在桌況允許的範圍內。 */
    @Test
    fun `accepted combo counts stay within the table limit`() {
        assertFailsWith<IllegalArgumentException> { ForcedRoundEndResolution.Accepted(RoundTransitionDirective.RepeatDealer, nextComboCount = -1) }
        assertFailsWith<IllegalArgumentException> {
            ForcedRoundEndResolution.Accepted(RoundTransitionDirective.RepeatDealer, nextComboCount = TableState.MAX_COMBO_COUNT + 1)
        }
    }

    /** 日麻、三麻與台灣宣告莊家與連莊次數。 */
    @Test
    fun `built-in rules declare the dealer and combo parameters`() {
        val modules = listOf(
            RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()),
            ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig()),
            TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig()),
        )

        modules.forEach { module ->
            assertEquals(DealerAndComboForcedRoundEndDeclaration, module.forcedRoundEndDeclaration(), module.id)
            assertEquals(listOf("dealer", "combo"), module.forcedRoundEndDeclaration().validatedParameters().map { it.key }, module.id)
        }
    }
}
