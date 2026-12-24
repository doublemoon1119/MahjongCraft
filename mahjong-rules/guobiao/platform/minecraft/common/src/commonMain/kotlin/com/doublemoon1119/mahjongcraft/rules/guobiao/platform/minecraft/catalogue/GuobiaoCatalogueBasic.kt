package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueExample
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoGameConfigTranslationKeys

/**
 * 國標麻將「基本玩法」分類的條目。
 *
 * 說明一律用通用說法，可調整的數值寫標準值並列出房間設定欄位。只有條目是否適用依設定判斷。
 *
 * @param config 房間設定或一般說明使用的設定。
 * @return 依顯示順序排列的條目。
 */
internal fun guobiaoCatalogueBasicsEntries(config: GuobiaoRuleConfig): List<RuleCatalogueEntry> = GuobiaoCatalogueBasic.entries.map { basic ->
    RuleCatalogueEntry(
        id = MahjongCraftMetadata.id("guobiao/catalogue/basics/${basic.slug}"),
        categoryId = BuiltInRuleCatalogueCategoryIds.BASICS,
        nameTranslationKey = basic.nameKey,
        descriptionTranslationKey = basic.descriptionKey,
        unavailableReasonTranslationKey = GuobiaoCatalogueKeys.FLOWERS_UNAVAILABLE.takeIf { basic == GuobiaoCatalogueBasic.Flowers && !config.useFlowerTiles },
        examples = basic.examples(),
        adjustableSettingNameKeys = basic.settingNameKeys,
    )
}

/** 條目的牌例：和牌條件列出一副四組加一對，花牌列出八張花牌。 */
private fun GuobiaoCatalogueBasic.examples(): List<RuleCatalogueExample> = when (this) {
    GuobiaoCatalogueBasic.Winning -> listOf(guobiaoCatalogueExample(GuobiaoFanType.MixedStraight).copy(titleTranslationKey = GuobiaoCatalogueKeys.EXAMPLE_STANDARD))
    GuobiaoCatalogueBasic.Flowers -> listOf(guobiaoFlowersExample())
    else -> emptyList()
}

/**
 * 國標麻將「基本玩法」的條目，排列順序即顯示順序。
 *
 * @property slug 條目代號。
 * @property nameKey 名稱翻譯鍵。
 * @property descriptionKey 說明翻譯鍵。
 * @property settingNameKeys 會改變這條說明的房間設定欄位名稱翻譯鍵。
 */
internal enum class GuobiaoCatalogueBasic(
    val slug: String,
    val nameKey: String,
    val descriptionKey: String,
    val settingNameKeys: List<String>,
) {
    /** 牌與手牌。 */
    Tiles(
        slug = "tiles",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.tiles",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.tiles.description",
        settingNameKeys = listOf(GuobiaoGameConfigTranslationKeys.USE_FLOWER_TILES),
    ),

    /** 和牌條件。 */
    Winning(
        slug = "winning",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.winning",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.winning.description",
        settingNameKeys = listOf(GuobiaoGameConfigTranslationKeys.MINIMUM_FAN),
    ),

    /** 計番方式。 */
    Counting(
        slug = "counting",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.counting",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.counting.description",
        settingNameKeys = emptyList(),
    ),

    /** 花牌與補花。 */
    Flowers(
        slug = "flowers",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.flowers",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.flowers.description",
        settingNameKeys = listOf(GuobiaoGameConfigTranslationKeys.USE_FLOWER_TILES, GuobiaoGameConfigTranslationKeys.OPTIONAL_FLOWER_REPLACEMENT),
    ),

    /** 鳴牌。 */
    Calls(
        slug = "calls",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.calls",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.calls.description",
        settingNameKeys = emptyList(),
    ),

    /** 付款。 */
    Payment(
        slug = "payment",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.payment",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.payment.description",
        settingNameKeys = emptyList(),
    ),

    /** 局數與座位。 */
    Schedule(
        slug = "schedule",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.schedule",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.schedule.description",
        settingNameKeys = listOf(GuobiaoGameConfigTranslationKeys.GAME_LENGTH),
    ),

    /** 流局。 */
    Draw(
        slug = "draw",
        nameKey = "mahjongcraft.guobiao.rule_catalogue.basics.draw",
        descriptionKey = "mahjongcraft.guobiao.rule_catalogue.basics.draw.description",
        settingNameKeys = emptyList(),
    ),
}
