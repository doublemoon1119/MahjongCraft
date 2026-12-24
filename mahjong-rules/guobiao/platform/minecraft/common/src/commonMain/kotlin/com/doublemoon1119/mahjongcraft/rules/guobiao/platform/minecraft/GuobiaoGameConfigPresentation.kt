package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.RULE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.boolField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.categories
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.choiceField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.intField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoGameConfigTranslationKeys

/** 國標麻將設定畫面的 schema。共用流程欄位由 registry 登記時附加。計分固定，沒有分數設定。 */
internal fun guobiaoGameConfigPresentation(): GameConfigPresentationDefinition = GameConfigPresentationDefinition(
    ruleModuleId = GuobiaoRuleModuleIds.GUOBIAO,
    descriptionTranslationKey = GuobiaoGameConfigTranslationKeys.DESCRIPTION,
    selectable = true,
    defaultRuleConfig = ::GuobiaoRuleConfig,
    categories = categories(),
    fields = listOf(
        choiceField(
            id = GuobiaoGameConfigIds.GAME_LENGTH,
            category = RULE,
            nameKey = GuobiaoGameConfigTranslationKeys.GAME_LENGTH,
            descriptionKey = GuobiaoGameConfigTranslationKeys.GAME_LENGTH_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(GuobiaoGameConfigIds.GAME_LENGTH_1, GuobiaoGameConfigTranslationKeys.OPTION_HANDS_1, GuobiaoGameLength.OneGame),
                BuiltInGameConfigOption(GuobiaoGameConfigIds.GAME_LENGTH_4, GuobiaoGameConfigTranslationKeys.OPTION_HANDS_4, GuobiaoGameLength.OneWind),
                BuiltInGameConfigOption(GuobiaoGameConfigIds.GAME_LENGTH_8, GuobiaoGameConfigTranslationKeys.OPTION_HANDS_8, GuobiaoGameLength.TwoWinds),
                BuiltInGameConfigOption(GuobiaoGameConfigIds.GAME_LENGTH_16, GuobiaoGameConfigTranslationKeys.OPTION_HANDS_16, GuobiaoGameLength.FourWinds),
            ),
            read = { it.guobiao.gameLength },
            update = { config, gameLength -> config.withGuobiao { copy(gameLength = gameLength) } },
        ),
        intField(
            id = GuobiaoGameConfigIds.MINIMUM_FAN,
            category = RULE,
            nameKey = GuobiaoGameConfigTranslationKeys.MINIMUM_FAN,
            descriptionKey = GuobiaoGameConfigTranslationKeys.MINIMUM_FAN_DESCRIPTION,
            minimum = 1,
            maximum = GuobiaoRuleConfig.STANDARD_MINIMUM_FAN,
            read = { it.guobiao.minimumWinConstraint },
            update = { config, number -> config.withGuobiao { copy(minimumWinConstraint = number) } },
        ),
        boolField(
            id = GuobiaoGameConfigIds.USE_FLOWER_TILES,
            category = RULE,
            nameKey = GuobiaoGameConfigTranslationKeys.USE_FLOWER_TILES,
            descriptionKey = GuobiaoGameConfigTranslationKeys.USE_FLOWER_TILES_DESCRIPTION,
            read = { it.guobiao.useFlowerTiles },
            update = { config, enabled -> config.withGuobiao { copy(useFlowerTiles = enabled) } },
        ),
        boolField(
            id = GuobiaoGameConfigIds.OPTIONAL_FLOWER_REPLACEMENT,
            category = RULE,
            nameKey = GuobiaoGameConfigTranslationKeys.OPTIONAL_FLOWER_REPLACEMENT,
            descriptionKey = GuobiaoGameConfigTranslationKeys.OPTIONAL_FLOWER_REPLACEMENT_DESCRIPTION,
            read = { it.guobiao.optionalFlowerReplacement },
            update = { config, enabled -> config.withGuobiao { copy(optionalFlowerReplacement = enabled) } },
        ),
    ),
)

/** 國標麻將的規則設定。 */
private val GameConfig.guobiao: GuobiaoRuleConfig get() = ruleConfig as GuobiaoRuleConfig

/** 將 [transform] 套用到國標麻將規則設定並回傳新的遊戲設定。 */
private fun GameConfig.withGuobiao(transform: GuobiaoRuleConfig.() -> GuobiaoRuleConfig): GameConfig = copy(ruleConfig = guobiao.transform())
