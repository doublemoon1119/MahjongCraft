package com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 [SingleQuantityDetailTextFormatter] 只處理自己單位的單一數值。 */
class SingleQuantityDetailTextFormatterTest {
    /** 單位相符的單一數值使用指定文字，數值為參數。 */
    @Test
    fun `a single quantity of the unit uses the translation key`() {
        val formatter = SingleQuantityDetailTextFormatter(unitId = "test:fan", translationKey = "test.fan_count")

        assertEquals(PresentationValue.TextValue("test.fan_count", listOf("8")), formatter.quantities(listOf(WinSettlementQuantity("test:fan", 8))))
    }

    /** 其他單位、多個數值與沒有數值時使用通用格式。 */
    @Test
    fun `other quantities use the fallback format`() {
        val formatter = SingleQuantityDetailTextFormatter(unitId = "test:fan", translationKey = "test.fan_count")
        val fan = WinSettlementQuantity("test:fan", 8)

        listOf(listOf(WinSettlementQuantity("test:han", 8)), listOf(fan, fan), emptyList()).forEach { quantities ->
            assertEquals(FallbackWinSettlementDetailTextFormatter.quantities(quantities), formatter.quantities(quantities))
        }
    }
}
