package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueEntryKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanGameConfigTranslationKeys

/** 四川麻將基本玩法與番種的圖鑑來源。 */
class SichuanCatalogueProvider : RuleCatalogueProvider {
    override val ruleModuleId: String = SichuanRuleModuleIds.SICHUAN

    /** 建立一般說明使用的四川麻將預設設定。 */
    override fun defaultRuleConfig(): MahjongRuleConfig = SichuanRuleConfig()

    /**
     * 依四川麻將設定建立圖鑑。
     *
     * @param config 房間或一般說明使用的規則設定。
     * @return 四川麻將圖鑑。設定型別不符時為 null。
     */
    override fun catalogue(config: MahjongRuleConfig): RuleCatalogue? {
        if (config !is SichuanRuleConfig) return null
        return RuleCatalogue(
            categories = listOf(
                RuleCatalogueCategory(BuiltInRuleCatalogueCategoryIds.BASICS, RuleCatalogueEntryKeys.CATEGORY_BASICS),
                RuleCatalogueCategory(SichuanCatalogueKeys.FAN_CATEGORY_ID, SichuanCatalogueKeys.FAN_CATEGORY),
            ),
            entries = sichuanCatalogueBasicsEntries(config) + SichuanFanType.entries.map { type -> type.toCatalogueEntry(config) },
        )
    }
}

/**
 * 將番種轉成圖鑑條目。
 *
 * @param config 房間設定。
 * @return 番種條目。
 */
private fun SichuanFanType.toCatalogueEntry(config: SichuanRuleConfig): RuleCatalogueEntry = RuleCatalogueEntry(
    id = MahjongCraftMetadata.id("sichuan/catalogue/fan/${name.lowercase()}"),
    categoryId = SichuanCatalogueKeys.FAN_CATEGORY_ID,
    nameTranslationKey = SichuanFanTranslationKeys.keyFor(this),
    descriptionTranslationKey = SichuanCatalogueKeys.FAN_DESCRIPTIONS.getValue(this),
    labels = listOf(RuleCatalogueLabel(fanLabel())),
    unavailableReasonTranslationKey = unavailableReason(config),
    adjustableSettingNameKeys = settingNameKeys(),
)

/** 番數標籤：牌型寫番數，加番寫加一番，天胡、地胡寫封頂。 */
private fun SichuanFanType.fanLabel(): String = when {
    this == SichuanFanType.HEAVENLY_WIN || this == SichuanFanType.EARTHLY_WIN -> SichuanCatalogueKeys.FAN_VALUE_CAP
    isPattern -> SichuanCatalogueKeys.FAN_VALUE_LABELS[fan]
    else -> SichuanCatalogueKeys.FAN_VALUE_PLUS_ONE
}

/** 番種依設定不會成立時的原因。 */
private fun SichuanFanType.unavailableReason(config: SichuanRuleConfig): String? = when (this) {
    SichuanFanType.SEVEN_PAIRS, SichuanFanType.FULL_FLUSH_SEVEN_PAIRS -> SichuanCatalogueKeys.SEVEN_PAIRS_UNAVAILABLE.takeIf { !config.sevenPairsAllowed }
    SichuanFanType.HEAVENLY_WIN, SichuanFanType.EARTHLY_WIN -> SichuanCatalogueKeys.HEAVENLY_AND_EARTHLY_UNAVAILABLE.takeIf { !config.heavenlyAndEarthlyWins }
    SichuanFanType.SELF_DRAW -> SichuanCatalogueKeys.SELF_DRAW_FAN_UNAVAILABLE.takeIf { config.scoreConfig.selfDrawBonus != SichuanSelfDrawBonus.ADD_FAN }
    else -> null
}

/** 會讓番種成立與否改變的房間設定欄位。 */
private fun SichuanFanType.settingNameKeys(): List<String> = when (this) {
    SichuanFanType.SEVEN_PAIRS, SichuanFanType.FULL_FLUSH_SEVEN_PAIRS -> listOf(SichuanGameConfigTranslationKeys.SEVEN_PAIRS)
    SichuanFanType.HEAVENLY_WIN, SichuanFanType.EARTHLY_WIN -> listOf(SichuanGameConfigTranslationKeys.HEAVENLY_AND_EARTHLY_WINS)
    SichuanFanType.SELF_DRAW -> listOf(SichuanGameConfigTranslationKeys.SELF_DRAW_BONUS)
    else -> emptyList()
}
