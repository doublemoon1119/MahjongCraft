package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds

/** 國標麻將的和牌結算版面：國標麻將模板與國標麻將專屬欄位。 */
object GuobiaoWinSettlementTemplates {
    /** 國標麻將結算模板 key。 */
    val TEMPLATE_KEY: String = MahjongCraftMetadata.id("guobiao/win_settlement")

    /** 番種與番數欄位。 */
    val FAN: PresentationFieldId = PresentationFieldId(GuobiaoWinSettlementIds.FAN_FIELD)

    /** 包含花牌的總番數欄位。 */
    val FAN_TOTAL: PresentationFieldId = PresentationFieldId(GuobiaoWinSettlementIds.FAN_TOTAL_FIELD)

    /** 贏家補出的花牌欄位。 */
    val FLOWERS: PresentationFieldId = PresentationFieldId(GuobiaoWinSettlementIds.FLOWERS_FIELD)

    /** 花牌列的小標題欄位。 */
    val FLOWERS_LABEL: PresentationFieldId = PresentationFieldId(MahjongCraftMetadata.id("guobiao/flowers_label"))

    /** 直接顯示規則提供內容的欄位。 */
    val EXTENSION_FIELDS: List<PresentationFieldId> = listOf(FAN, FAN_TOTAL, FLOWERS)

    /** 國標麻將結算模板：沿用共用骨架，規則專屬列是花牌，沒有花牌時不顯示；清單是番種，左下是總番數。 */
    val TEMPLATE: WinSettlementPresentationTemplate = WinSettlementPresentationTemplate(
        key = TEMPLATE_KEY,
        root = StandardWinSettlementLayout.root(
            title = BuiltInWinSettlementFieldIds.OUTCOME_TITLE,
            ruleRow = PresentationLayout.IfPresent(
                fieldId = FLOWERS,
                child = StandardWinSettlementLayout.labeledTiles(label = FLOWERS_LABEL, tiles = StandardWinSettlementLayout.smallTiles(FLOWERS)),
            ),
            entries = FAN,
            summaries = listOf(StandardWinSettlementLayout.summary(FAN_TOTAL)),
        ),
        winnerTileDetailFields = setOf(FLOWERS),
    )
}
