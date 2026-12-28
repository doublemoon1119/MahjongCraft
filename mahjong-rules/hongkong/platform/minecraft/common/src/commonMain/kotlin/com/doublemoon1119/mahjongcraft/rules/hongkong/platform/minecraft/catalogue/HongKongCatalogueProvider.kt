package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntryKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongGameConfigTranslationKeys

/** 香港麻將基本玩法與番種的圖鑑來源。番種依番數分頁，由低到高排列。 */
class HongKongCatalogueProvider : RuleCatalogueProvider {
    override val ruleModuleId: String = HongKongRuleModuleIds.HONG_KONG

    @Suppress("OVERRIDE_DEPRECATION")
    override fun defaultRuleConfig(): MahjongRuleConfig = HongKongRuleConfig()

    override fun catalogue(config: MahjongRuleConfig): RuleCatalogue? {
        if (config !is HongKongRuleConfig) return null
        return RuleCatalogue(
            categories = listOf(RuleCatalogueCategory(BuiltInRuleCatalogueCategoryIds.BASICS, RuleCatalogueEntryKeys.CATEGORY_BASICS)) +
                HongKongCatalogueKeys.FAN_VALUES.map { (fan, nameKey) -> RuleCatalogueCategory(fanCategoryId(fan), nameKey) },
            entries = hongKongCatalogueBasicsEntries(config) + HongKongFanType.entries.sortedBy { it.fan }.map { type -> type.toCatalogueEntry(config) },
        )
    }
}

/**
 * 取得番數分頁的 ID。
 *
 * @param fan 番數。
 * @return 分頁 ID。
 */
private fun fanCategoryId(fan: Int): String = MahjongCraftMetadata.id("hongkong/catalogue/category/fan_$fan")

/**
 * 將番種轉成圖鑑條目。
 *
 * @param config 房間設定。
 * @return 番種條目。
 */
private fun HongKongFanType.toCatalogueEntry(config: HongKongRuleConfig): RuleCatalogueEntry {
    val unavailableReasonKey = when (this) {
        in FLOWER_FANS -> HongKongCatalogueKeys.FLOWERS_UNAVAILABLE.takeUnless { config.useFlowerTiles }
        HongKongFanType.ConcealedHand -> HongKongCatalogueKeys.CONCEALED_HAND_UNAVAILABLE.takeIf { config.useFlowerTiles }
        else -> null
    }
    return RuleCatalogueEntry(
        id = MahjongCraftMetadata.id("hongkong/catalogue/fan/${HongKongFanTranslationKeys.keyFor(this).removePrefix(HongKongFanTranslationKeys.PREFIX)}"),
        categoryId = fanCategoryId(fan),
        nameTranslationKey = HongKongFanTranslationKeys.keyFor(this),
        descriptionTranslationKey = HongKongCatalogueKeys.FAN_DESCRIPTIONS.getValue(this),
        labels = listOf(RuleCatalogueLabel(HongKongCatalogueKeys.FAN_VALUES.getValue(fan))),
        unavailableReasonTranslationKey = unavailableReasonKey,
        examples = listOf(hongKongCatalogueExample(this)),
        adjustableSettingNameKeys = if (this in FLOWER_FANS || this == HongKongFanType.ConcealedHand) listOf(HongKongGameConfigTranslationKeys.USE_FLOWER_TILES) else emptyList(),
    )
}

/** 只在使用花牌時成立的番種。 */
private val FLOWER_FANS: Set<HongKongFanType> = setOf(
    HongKongFanType.BigFlowerWin,
    HongKongFanType.SmallFlowerWin,
    HongKongFanType.FlowerSet,
    HongKongFanType.SeatFlower,
    HongKongFanType.NoFlowers,
)
