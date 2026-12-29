package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntryKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoGameConfigTranslationKeys

/** 國標麻將基本玩法與番種的圖鑑來源。番種依番數分頁，由低到高排列。 */
class GuobiaoCatalogueProvider : RuleCatalogueProvider {
    override val ruleModuleId: String = GuobiaoRuleModuleIds.GUOBIAO

    @Suppress("OVERRIDE_DEPRECATION")
    override fun defaultRuleConfig(): MahjongRuleConfig = GuobiaoRuleConfig()

    override fun catalogue(config: MahjongRuleConfig): RuleCatalogue? {
        if (config !is GuobiaoRuleConfig) return null
        return RuleCatalogue(
            categories = listOf(RuleCatalogueCategory(BuiltInRuleCatalogueCategoryIds.BASICS, RuleCatalogueEntryKeys.CATEGORY_BASICS)) +
                GuobiaoCatalogueKeys.FAN_VALUES.map { (fan, nameKey) -> RuleCatalogueCategory(fanCategoryId(fan), nameKey) },
            entries = guobiaoCatalogueBasicsEntries(config) + GuobiaoFanType.entries.sortedBy { it.fan }.map { type -> type.toCatalogueEntry(config) },
        )
    }
}

/**
 * 取得番數分頁的 ID。
 *
 * @param fan 番數。
 * @return 分頁 ID。
 */
private fun fanCategoryId(fan: Int): String = MahjongCraftMetadata.id("guobiao/catalogue/category/fan_$fan")

/**
 * 將番種轉成圖鑑條目。
 *
 * @param config 房間設定。
 * @return 番種條目。
 */
private fun GuobiaoFanType.toCatalogueEntry(config: GuobiaoRuleConfig): RuleCatalogueEntry {
    val isFlower = this == GuobiaoFanType.FlowerTile
    return RuleCatalogueEntry(
        id = MahjongCraftMetadata.id("guobiao/catalogue/fan/${GuobiaoFanTranslationKeys.keyFor(this).removePrefix(GuobiaoFanTranslationKeys.PREFIX)}"),
        categoryId = fanCategoryId(fan),
        nameTranslationKey = GuobiaoFanTranslationKeys.keyFor(this),
        descriptionTranslationKey = GuobiaoCatalogueKeys.FAN_DESCRIPTIONS.getValue(this),
        labels = listOf(RuleCatalogueLabel(GuobiaoCatalogueKeys.FAN_VALUES.getValue(fan))),
        unavailableReasonTranslationKey = GuobiaoCatalogueKeys.FLOWERS_UNAVAILABLE.takeIf { isFlower && !config.useFlowerTiles },
        examples = listOf(guobiaoCatalogueExample(this)),
        adjustableSettingNameKeys = if (isFlower) listOf(GuobiaoGameConfigTranslationKeys.USE_FLOWER_TILES) else emptyList(),
    )
}
