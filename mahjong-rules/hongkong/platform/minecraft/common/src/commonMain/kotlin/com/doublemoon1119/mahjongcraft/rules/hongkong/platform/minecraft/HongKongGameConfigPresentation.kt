package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.RULE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.SCORE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.boolField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.categories
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.choiceField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.intField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongGameConfigTranslationKeys

/** 香港麻將設定畫面的 schema。共用流程欄位由 registry 登記時附加。 */
internal fun hongKongGameConfigPresentation(): GameConfigPresentationDefinition = GameConfigPresentationDefinition(
    ruleModuleId = HongKongRuleModuleIds.HONG_KONG,
    descriptionTranslationKey = HongKongGameConfigTranslationKeys.DESCRIPTION,
    selectable = true,
    defaultRuleConfig = ::HongKongRuleConfig,
    categories = categories(),
    fields = listOf(
        choiceField(
            id = HongKongGameConfigIds.GAME_LENGTH,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.GAME_LENGTH,
            descriptionKey = HongKongGameConfigTranslationKeys.GAME_LENGTH_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(HongKongGameConfigIds.GAME_LENGTH_1, HongKongGameConfigTranslationKeys.OPTION_HANDS_1, HongKongGameLength.OneGame),
                BuiltInGameConfigOption(HongKongGameConfigIds.GAME_LENGTH_4, HongKongGameConfigTranslationKeys.OPTION_HANDS_4, HongKongGameLength.OneWind),
                BuiltInGameConfigOption(HongKongGameConfigIds.GAME_LENGTH_8, HongKongGameConfigTranslationKeys.OPTION_HANDS_8, HongKongGameLength.TwoWinds),
                BuiltInGameConfigOption(HongKongGameConfigIds.GAME_LENGTH_16, HongKongGameConfigTranslationKeys.OPTION_HANDS_16, HongKongGameLength.FourWinds),
            ),
            read = { it.hongKong.gameLength },
            update = { config, gameLength -> config.withHongKong { copy(gameLength = gameLength) } },
        ),
        intField(
            id = HongKongGameConfigIds.MINIMUM_FAN,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.MINIMUM_FAN,
            descriptionKey = HongKongGameConfigTranslationKeys.MINIMUM_FAN_DESCRIPTION,
            minimum = HongKongRuleConfig.MINIMUM_FAN_RANGE.first,
            maximum = HongKongRuleConfig.MINIMUM_FAN_RANGE.last,
            read = { it.hongKong.minimumWinConstraint },
            update = { config, number -> config.withHongKong { copy(minimumWinConstraint = number) } },
        ),
        boolField(
            id = HongKongGameConfigIds.USE_FLOWER_TILES,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.USE_FLOWER_TILES,
            descriptionKey = HongKongGameConfigTranslationKeys.USE_FLOWER_TILES_DESCRIPTION,
            read = { it.hongKong.useFlowerTiles },
            update = { config, enabled -> config.withHongKong { copy(useFlowerTiles = enabled) } },
        ),
        boolField(
            id = HongKongGameConfigIds.MULTIPLE_WINNERS,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.MULTIPLE_WINNERS,
            descriptionKey = HongKongGameConfigTranslationKeys.MULTIPLE_WINNERS_DESCRIPTION,
            read = { it.hongKong.multipleWinners },
            update = { config, enabled -> config.withHongKong { copy(multipleWinners = enabled) } },
        ),
        boolField(
            id = HongKongGameConfigIds.LIABILITY,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.LIABILITY,
            descriptionKey = HongKongGameConfigTranslationKeys.LIABILITY_DESCRIPTION,
            read = { it.hongKong.liability },
            update = { config, enabled -> config.withHongKong { copy(liability = enabled) } },
        ),
        boolField(
            id = HongKongGameConfigIds.DEALER_REPEATS,
            category = RULE,
            nameKey = HongKongGameConfigTranslationKeys.DEALER_REPEATS,
            descriptionKey = HongKongGameConfigTranslationKeys.DEALER_REPEATS_DESCRIPTION,
            read = { it.hongKong.dealerRepeats },
            update = { config, enabled -> config.withHongKong { copy(dealerRepeats = enabled) } },
        ),
        choiceField(
            id = HongKongGameConfigIds.DISCARD_PAYMENT,
            category = SCORE,
            nameKey = HongKongGameConfigTranslationKeys.DISCARD_PAYMENT,
            descriptionKey = HongKongGameConfigTranslationKeys.DISCARD_PAYMENT_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(HongKongGameConfigIds.DISCARD_PAYMENT_DISCARDER_ONLY, HongKongGameConfigTranslationKeys.OPTION_DISCARDER_ONLY, HongKongDiscardPayment.DiscarderOnly),
                BuiltInGameConfigOption(HongKongGameConfigIds.DISCARD_PAYMENT_SHARED, HongKongGameConfigTranslationKeys.OPTION_SHARED, HongKongDiscardPayment.Shared),
            ),
            read = { it.hongKong.scoreConfig.discardPayment },
            update = { config, discardPayment -> config.withHongKong { copy(scoreConfig = scoreConfig.copy(discardPayment = discardPayment)) } },
        ),
        choiceField(
            id = HongKongGameConfigIds.POINT_SCALE,
            category = SCORE,
            nameKey = HongKongGameConfigTranslationKeys.POINT_SCALE,
            descriptionKey = HongKongGameConfigTranslationKeys.POINT_SCALE_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(HongKongGameConfigIds.POINT_SCALE_HALF_SPICY, HongKongGameConfigTranslationKeys.OPTION_HALF_SPICY, HongKongPointScale.HalfSpicy),
                BuiltInGameConfigOption(HongKongGameConfigIds.POINT_SCALE_FULL_SPICY, HongKongGameConfigTranslationKeys.OPTION_FULL_SPICY, HongKongPointScale.FullSpicy),
            ),
            read = { it.hongKong.scoreConfig.pointScale },
            update = { config, pointScale -> config.withHongKong { copy(scoreConfig = scoreConfig.copy(pointScale = pointScale)) } },
        ),
    ),
)

/** 香港麻將的規則設定。 */
private val GameConfig.hongKong: HongKongRuleConfig get() = ruleConfig as HongKongRuleConfig

/** 將 [transform] 套用到香港麻將規則設定並回傳新的遊戲設定。 */
private fun GameConfig.withHongKong(transform: HongKongRuleConfig.() -> HongKongRuleConfig): GameConfig = copy(ruleConfig = hongKong.transform())
