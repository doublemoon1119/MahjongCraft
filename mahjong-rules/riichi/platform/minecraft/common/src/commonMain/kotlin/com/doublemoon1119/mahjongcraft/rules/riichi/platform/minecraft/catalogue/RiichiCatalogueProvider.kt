package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntryKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiFamilyRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiYakuTranslationKeys
import kotlin.reflect.KClass

/**
 * 日麻（四人或三人）說明目錄來源，只組成說明與範例，不執行和牌或計分判定。
 *
 * 三人日麻（[RiichiFamilyRuleConfig.usesThreePlayerTiles]）多列拔北寶牌，並省略只有四人才會發生的四風連打與四家立直。
 *
 * @property ruleModuleId 目錄所屬的規則模組識別碼。
 * @property configClass 這份目錄接受的規則配置型別。
 * @property defaultConfig 一般說明用的規則配置。
 */
class RiichiCatalogueProvider(
    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI,
    private val configClass: KClass<out RiichiFamilyRuleConfig> = RiichiRuleConfig::class,
    private val defaultConfig: () -> RiichiFamilyRuleConfig = ::RiichiRuleConfig,
) : RuleCatalogueProvider {
    /** 建立一般說明用配置，不表示任一場對局的實際設定。 */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun defaultRuleConfig(): MahjongRuleConfig = defaultConfig()

    /**
     * 依日麻配置調整說明條件。不支援其他規則配置。
     *
     * @param config 已知配置或一般說明配置。
     * @return 日麻目錄，或配置型別不匹配時的 null。
     */
    override fun catalogue(config: MahjongRuleConfig): RuleCatalogue? {
        if (!configClass.isInstance(config)) return null
        config as RiichiFamilyRuleConfig
        return RuleCatalogue(
            categories = listOf(RuleCatalogueCategory(BuiltInRuleCatalogueCategoryIds.BASICS, RuleCatalogueEntryKeys.CATEGORY_BASICS)) +
                RiichiCatalogueCategory.entries.map { RuleCatalogueCategory(it.id, it.nameKey) },
            entries = riichiCatalogueBasicsEntries(config) + RiichiCatalogueYaku.entries
                .filter { definition -> definition.type != RiichiYakuType.NukiDora || config.usesThreePlayerTiles }
                .map { definition ->
                    RuleCatalogueEntry(
                        id = definition.id,
                        categoryId = definition.category.id,
                        nameTranslationKey = if (definition == RiichiCatalogueYaku.Dragon) RiichiCatalogueKeys.DRAGON_NAME else RiichiYakuTranslationKeys.keyFor(definition.type),
                        descriptionTranslationKey = definition.descriptionKey,
                        labels = buildList {
                            add(definition.valueKey)
                            definition.conditionKey?.let(::add)
                            if (definition.type == RiichiYakuType.Tanyao && !config.allowOpenTanyao) add(RiichiCatalogueKeys.CLOSED_ONLY)
                            if (definition.type.isLocal) add(RiichiCatalogueKeys.LOCAL_YAKU)
                        }.map(::riichiCatalogueLabel),
                        unavailableReasonTranslationKey = when {
                            definition.type in MIDDLE_CHARACTER_YAKU && config.usesThreePlayerTiles -> RiichiCatalogueKeys.THREE_PLAYER_TILES_UNAVAILABLE
                            definition.type.isLocal && !config.useLocalYaku -> RiichiCatalogueKeys.LOCAL_YAKU_UNAVAILABLE
                            definition.type == RiichiYakuType.AkaDora && config.redDoraCount == 0 -> RiichiCatalogueKeys.RED_DORA_UNAVAILABLE
                            else -> null
                        },
                        examples = riichiCatalogueExamples(definition.type, config.usesThreePlayerTiles),
                        additionalCategoryIds = if (definition.type.isLocal) listOf(RiichiCatalogueCategory.Local.id) else emptyList(),
                    )
                } + riichiCatalogueSpecialEntries(config),
        )
    }

    private companion object {
        /** 一定要用到二～八萬才能成立的役種。三人日麻的牌組沒有這些牌。 */
        val MIDDLE_CHARACTER_YAKU: Set<RiichiYakuType> = setOf(RiichiYakuType.SanshokuDoujun, RiichiYakuType.Daisuurin)
    }
}

/** 建立不經一般手牌役種判定的特殊結算與途中流局說明。三人日麻沒有四風連打與四家立直。 */
private fun riichiCatalogueSpecialEntries(config: RiichiFamilyRuleConfig): List<RuleCatalogueEntry> = RiichiCatalogueSpecial.entries
    .filter { definition ->
        !config.usesThreePlayerTiles || (definition != RiichiCatalogueSpecial.SuufonRenda && definition != RiichiCatalogueSpecial.SuuchaRiichi)
    }
    .map { definition ->
        val isMangan = definition == RiichiCatalogueSpecial.NagashiMangan
        RuleCatalogueEntry(
            id = definition.id,
            categoryId = if (isMangan) RiichiCatalogueCategory.Mangan.id else RiichiCatalogueCategory.AbortiveDraw.id,
            nameTranslationKey = definition.nameKey,
            descriptionTranslationKey = definition.descriptionKey,
            labels = if (isMangan) listOf(riichiCatalogueLabel(RiichiCatalogueKeys.MANGAN)) else emptyList(),
        )
    }

/**
 * 建立日麻標籤，需要解釋的標籤附上說明。
 *
 * @param key 標籤翻譯鍵。
 * @return 目錄標籤。
 */
private fun riichiCatalogueLabel(key: String): RuleCatalogueLabel = RuleCatalogueLabel(
    nameTranslationKey = key,
    descriptionTranslationKey = when (key) {
        RiichiCatalogueKeys.BONUS_ONLY -> RiichiCatalogueKeys.BONUS_ONLY_DESCRIPTION
        RiichiCatalogueKeys.CLOSED_ONLY -> RiichiCatalogueKeys.CLOSED_ONLY_DESCRIPTION
        RiichiCatalogueKeys.LOCAL_YAKU -> RiichiCatalogueKeys.LOCAL_YAKU_DESCRIPTION
        RiichiCatalogueKeys.OPEN_HAN_1, RiichiCatalogueKeys.OPEN_HAN_2, RiichiCatalogueKeys.OPEN_HAN_5 -> RiichiCatalogueKeys.OPEN_HAN_DESCRIPTION
        else -> null
    },
)
