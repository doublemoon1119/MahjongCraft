package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongTranslationKeys

/** 香港麻將的食糊結算版面：香港麻將模板與香港麻將專屬欄位。 */
object HongKongWinSettlementTemplates {
    /** 香港麻將結算模板 key。 */
    val TEMPLATE_KEY: String = MahjongCraftMetadata.id("hongkong/win_settlement")

    /** 番種與番數欄位。 */
    val FAN: PresentationFieldId = PresentationFieldId(HongKongWinSettlementIds.FAN_FIELD)

    /** 套用上限後的總番數欄位。 */
    val FAN_TOTAL: PresentationFieldId = PresentationFieldId(HongKongWinSettlementIds.FAN_TOTAL_FIELD)

    /** 贏家亮出的花牌欄位。花糊時不含最後亮出的那張。 */
    val FLOWERS: PresentationFieldId = PresentationFieldId(HongKongWinSettlementIds.FLOWERS_FIELD)

    /** 花糊時最後亮出的花牌欄位。 */
    val WINNING_FLOWER: PresentationFieldId = PresentationFieldId(HongKongWinSettlementIds.WINNING_FLOWER_FIELD)

    /** 花牌列的小標題欄位。 */
    val FLOWERS_LABEL: PresentationFieldId = PresentationFieldId(MahjongCraftMetadata.id("hongkong/flowers_label"))

    /** 直接顯示規則提供內容的欄位。 */
    val EXTENSION_FIELDS: List<PresentationFieldId> = listOf(FAN, FAN_TOTAL, FLOWERS, WINNING_FLOWER)

    /**
     * 香港麻將結算模板：沿用共用骨架，規則專屬列是花牌，沒有花牌時不顯示；清單是番種，左下是總番數。
     *
     * 花糊時，最後亮出的花牌隔開接在最後。花糊不攤牌，沒有手牌列，花牌列往上補位。
     */
    val TEMPLATE: WinSettlementPresentationTemplate = WinSettlementPresentationTemplate(
        key = TEMPLATE_KEY,
        root = StandardWinSettlementLayout.root(
            title = BuiltInWinSettlementFieldIds.OUTCOME_TITLE,
            ruleRow = PresentationLayout.IfPresent(
                fieldId = FLOWERS,
                child = StandardWinSettlementLayout.labeledTiles(
                    label = FLOWERS_LABEL,
                    tiles = PresentationLayout.Row(
                        children = listOf(StandardWinSettlementLayout.smallTiles(FLOWERS), PresentationLayout.IfPresent(WINNING_FLOWER, separatedWinningFlower())),
                        spacing = 2f,
                    ),
                ),
            ),
            entries = FAN,
            summaries = listOf(StandardWinSettlementLayout.summary(FAN_TOTAL)),
        ),
        detailFieldLabelKeys = mapOf(WINNING_FLOWER to HongKongTranslationKeys.SETTLEMENT_WINNING_FLOWER),
        winnerTileDetailFields = setOf(FLOWERS),
    )

    /** 花糊時最後亮出的花牌，和前面的花牌隔開。 */
    private fun separatedWinningFlower(): PresentationLayout = PresentationLayout.Row(
        children = listOf(PresentationLayout.Spacer(width = 3f), StandardWinSettlementLayout.smallTiles(WINNING_FLOWER)),
    )
}
