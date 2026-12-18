package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanGameConfigTranslationKeys

/**
 * 四川麻將「基本玩法」分類的條目。
 *
 * 說明一律用通用說法，可調整的數值寫標準值並列出房間設定欄位。只有條目是否適用依設定判斷。
 *
 * @param config 房間設定或一般說明使用的設定。
 * @return 依顯示順序排列的條目。
 */
internal fun sichuanCatalogueBasicsEntries(config: SichuanRuleConfig): List<RuleCatalogueEntry> = SichuanCatalogueBasic.entries.map { basic ->
    RuleCatalogueEntry(
        id = MahjongCraftMetadata.id("sichuan/catalogue/basics/${basic.slug}"),
        categoryId = BuiltInRuleCatalogueCategoryIds.BASICS,
        nameTranslationKey = basic.nameKey,
        descriptionTranslationKey = basic.descriptionKey,
        unavailableReasonTranslationKey = basic.unavailableReason(config),
        adjustableSettingNameKeys = basic.settingNameKeys,
    )
}

/**
 * 條目依設定不適用時的原因。
 *
 * @param config 房間設定。
 * @return 不適用的原因翻譯鍵。適用時為 null。
 */
private fun SichuanCatalogueBasic.unavailableReason(config: SichuanRuleConfig): String? = when (this) {
    SichuanCatalogueBasic.Exchange -> SichuanCatalogueKeys.NO_EXCHANGE_UNAVAILABLE.takeIf { config.variant == SichuanVariant.NO_EXCHANGE }
    SichuanCatalogueBasic.VoidSuit -> SichuanCatalogueKeys.VOID_SUIT_UNAVAILABLE.takeIf { !config.voidSuitRequired }
    SichuanCatalogueBasic.PassedWin -> SichuanCatalogueKeys.PASSED_WIN_UNAVAILABLE.takeIf { !config.passedWinRestriction }
    else -> null
}

/**
 * 四川麻將「基本玩法」的條目，排列順序即顯示順序。
 *
 * @property slug 條目代號。
 * @property nameKey 名稱翻譯鍵。
 * @property descriptionKey 說明翻譯鍵。
 * @property settingNameKeys 會改變這條說明的房間設定欄位名稱翻譯鍵。
 */
internal enum class SichuanCatalogueBasic(
    val slug: String,
    val nameKey: String,
    val descriptionKey: String,
    val settingNameKeys: List<String>,
) {
    /** 牌與手牌。 */
    Tiles(
        slug = "tiles",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.tiles",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.tiles.description",
        settingNameKeys = emptyList(),
    ),

    /** 換三張與棄三張。 */
    Exchange(
        slug = "exchange",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.exchange",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.exchange.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.VARIANT, SichuanGameConfigTranslationKeys.EXCHANGE_DIRECTION),
    ),

    /** 定缺。 */
    VoidSuit(
        slug = "void_suit",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.void_suit",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.void_suit.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.VOID_SUIT),
    ),

    /** 和牌條件。 */
    Winning(
        slug = "winning",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.winning",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.winning.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.SEVEN_PAIRS),
    ),

    /** 碰與槓。 */
    Calls(
        slug = "calls",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.calls",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.calls.description",
        settingNameKeys = emptyList(),
    ),

    /** 和牌之後。 */
    AfterWin(
        slug = "after_win",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.after_win",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.after_win.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.AFTER_WIN),
    ),

    /** 放過和牌。 */
    PassedWin(
        slug = "passed_win",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.passed_win",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.passed_win.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.PASSED_WIN_RESTRICTION),
    ),

    /** 番數與付款。 */
    Payment(
        slug = "payment",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.payment",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.payment.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.BASE_SCORE, SichuanGameConfigTranslationKeys.FAN_CAP, SichuanGameConfigTranslationKeys.SELF_DRAW_BONUS),
    ),

    /** 槓的收付。 */
    Kan(
        slug = "kan",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.kan",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.kan.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.KAN_TRANSFER),
    ),

    /** 流局。 */
    Draw(
        slug = "draw",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.draw",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.draw.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.FLOWER_PIG_CHECK, SichuanGameConfigTranslationKeys.NOT_READY_CHECK, SichuanGameConfigTranslationKeys.KAN_REFUND),
    ),

    /** 局數與莊家。 */
    Schedule(
        slug = "schedule",
        nameKey = "mahjongcraft.sichuan.rule_catalogue.basics.schedule",
        descriptionKey = "mahjongcraft.sichuan.rule_catalogue.basics.schedule.description",
        settingNameKeys = listOf(SichuanGameConfigTranslationKeys.GAME_LENGTH),
    ),
}
