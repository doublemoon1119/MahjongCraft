package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementFieldIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationFieldId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.StandardWinSettlementLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationTemplate
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds

/** 四川麻將的和牌結算版面：四川麻將模板與四川麻將專屬欄位。 */
object SichuanWinSettlementTemplates {
    /** 四川麻將結算模板 key。 */
    val TEMPLATE_KEY: String = MahjongCraftMetadata.id("sichuan/win_settlement")

    /** 番種與番數欄位。 */
    val FAN: PresentationFieldId = PresentationFieldId(SichuanWinSettlementIds.FAN_FIELD)

    /** 計入付款的番數欄位。 */
    val FAN_TOTAL: PresentationFieldId = PresentationFieldId(SichuanWinSettlementIds.FAN_TOTAL_FIELD)

    /** 直接顯示規則提供內容的欄位。 */
    val EXTENSION_FIELDS: List<PresentationFieldId> = listOf(FAN, FAN_TOTAL)

    /** 四川麻將結算模板：沿用共用骨架，沒有規則專屬列，清單是番種，左下是計入付款的番數。 */
    val TEMPLATE: WinSettlementPresentationTemplate = WinSettlementPresentationTemplate(
        key = TEMPLATE_KEY,
        root = StandardWinSettlementLayout.root(
            title = BuiltInWinSettlementFieldIds.OUTCOME_TITLE,
            ruleRow = null,
            entries = FAN,
            summaries = listOf(StandardWinSettlementLayout.summary(FAN_TOTAL)),
        ),
    )
}
