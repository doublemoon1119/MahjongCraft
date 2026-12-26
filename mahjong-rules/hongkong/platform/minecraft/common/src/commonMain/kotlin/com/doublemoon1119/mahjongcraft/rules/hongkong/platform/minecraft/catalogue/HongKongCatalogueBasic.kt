package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueExample
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongGameConfigTranslationKeys

/**
 * 香港麻將「基本玩法」分類的條目。
 *
 * 說明一律用通用說法，可調整的數值寫標準值並列出房間設定欄位。只有條目是否適用依設定判斷。
 *
 * @param config 房間設定或一般說明使用的設定。
 * @return 依顯示順序排列的條目。
 */
internal fun hongKongCatalogueBasicsEntries(config: HongKongRuleConfig): List<RuleCatalogueEntry> = HongKongCatalogueBasic.entries.map { basic ->
    RuleCatalogueEntry(
        id = MahjongCraftMetadata.id("hongkong/catalogue/basics/${basic.slug}"),
        categoryId = BuiltInRuleCatalogueCategoryIds.BASICS,
        nameTranslationKey = basic.nameKey,
        descriptionTranslationKey = basic.descriptionKey,
        unavailableReasonTranslationKey = HongKongCatalogueKeys.FLOWERS_UNAVAILABLE.takeIf { basic == HongKongCatalogueBasic.Flowers && !config.useFlowerTiles },
        examples = basic.examples(),
        adjustableSettingNameKeys = basic.settingNameKeys,
    )
}

/** 條目的牌例：食糊條件列出一副四組加一對，花牌列出八張花牌。 */
private fun HongKongCatalogueBasic.examples(): List<RuleCatalogueExample> = when (this) {
    HongKongCatalogueBasic.Winning -> listOf(hongKongCatalogueExample(HongKongFanType.AllSequences).copy(titleTranslationKey = HongKongCatalogueKeys.EXAMPLE_STANDARD, descriptionTranslationKey = null))
    HongKongCatalogueBasic.Flowers -> listOf(hongKongFlowersExample(HongKongTileTypes.ALL))
    else -> emptyList()
}

/**
 * 香港麻將「基本玩法」的條目，排列順序即顯示順序。
 *
 * @property slug 條目代號。
 * @property nameKey 名稱翻譯鍵。
 * @property descriptionKey 說明翻譯鍵。
 * @property settingNameKeys 會改變這條說明的房間設定欄位名稱翻譯鍵。
 */
internal enum class HongKongCatalogueBasic(
    val slug: String,
    val nameKey: String,
    val descriptionKey: String,
    val settingNameKeys: List<String>,
) {
    /** 牌與手牌。 */
    Tiles(
        slug = "tiles",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.tiles",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.tiles.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.USE_FLOWER_TILES),
    ),

    /** 食糊條件。 */
    Winning(
        slug = "winning",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.winning",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.winning.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.MINIMUM_FAN, HongKongGameConfigTranslationKeys.MULTIPLE_WINNERS),
    ),

    /** 計番方式。 */
    Counting(
        slug = "counting",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.counting",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.counting.description",
        settingNameKeys = emptyList(),
    ),

    /** 花牌與補花。 */
    Flowers(
        slug = "flowers",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.flowers",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.flowers.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.USE_FLOWER_TILES),
    ),

    /** 鳴牌。 */
    Calls(
        slug = "calls",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.calls",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.calls.description",
        settingNameKeys = emptyList(),
    ),

    /** 過水。 */
    Passing(
        slug = "passing",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.passing",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.passing.description",
        settingNameKeys = emptyList(),
    ),

    /** 付分。 */
    Payment(
        slug = "payment",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.payment",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.payment.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.DISCARD_PAYMENT, HongKongGameConfigTranslationKeys.POINT_SCALE),
    ),

    /** 包牌。 */
    Liability(
        slug = "liability",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.liability",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.liability.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.LIABILITY),
    ),

    /** 局數與座位。 */
    Schedule(
        slug = "schedule",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.schedule",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.schedule.description",
        settingNameKeys = listOf(HongKongGameConfigTranslationKeys.GAME_LENGTH, HongKongGameConfigTranslationKeys.DEALER_REPEATS),
    ),

    /** 流局。 */
    Draw(
        slug = "draw",
        nameKey = "mahjongcraft.hongkong.rule_catalogue.basics.draw",
        descriptionKey = "mahjongcraft.hongkong.rule_catalogue.basics.draw.description",
        settingNameKeys = emptyList(),
    ),
}
