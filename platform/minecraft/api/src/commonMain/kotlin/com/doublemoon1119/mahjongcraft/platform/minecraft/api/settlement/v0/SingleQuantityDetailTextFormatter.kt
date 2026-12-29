package com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity

/**
 * 把單一數值顯示成帶數字的文字，例如總番數「8 番」。不是剛好一個 [unitId] 單位的數值時使用通用格式。
 *
 * @property unitId 可以顯示的數值單位。
 * @property translationKey 顯示文字的 translation key，參數為數值。
 */
class SingleQuantityDetailTextFormatter(
    private val unitId: String,
    private val translationKey: String,
) : WinSettlementDetailTextFormatter by FallbackWinSettlementDetailTextFormatter {
    override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = quantities.singleOrNull()
        ?.takeIf { it.unitId == unitId }
        ?.let { PresentationValue.TextValue(translationKey, listOf(it.amount.toString())) }
        ?: FallbackWinSettlementDetailTextFormatter.quantities(quantities)
}
