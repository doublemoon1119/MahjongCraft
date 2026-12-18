package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.RULE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.SCORE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.boolField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.categories
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.choiceField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.intField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigLockedField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigVariantDefinition
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanGameConfigTranslationKeys

/**
 * 四川麻將設定畫面的 schema。共用流程欄位由 registry 登記時附加。
 *
 * 標準玩法是換三張，以規則登記的玩法顯示；另有棄三張與不換三張兩種玩法。棄三張固定不承認七對、必須定缺；不換三張的玩法沒有換牌方向。
 */
internal fun sichuanGameConfigPresentation(): GameConfigPresentationDefinition = GameConfigPresentationDefinition(
    ruleModuleId = SichuanRuleModuleIds.SICHUAN,
    descriptionTranslationKey = SichuanGameConfigTranslationKeys.DESCRIPTION,
    selectable = true,
    defaultRuleConfig = ::SichuanRuleConfig,
    categories = categories(),
    variants = listOf(
        GameConfigVariantDefinition(
            id = SichuanGameConfigIds.THREE_TILE_EXCHANGE_VARIANT,
            nameTranslationKey = SichuanGameConfigTranslationKeys.THREE_TILE_EXCHANGE_VARIANT,
            descriptionTranslationKey = SichuanGameConfigTranslationKeys.THREE_TILE_EXCHANGE_VARIANT_DESCRIPTION,
            identifyingValues = mapOf(SichuanGameConfigIds.VARIANT to GameConfigPresentationValue.ChoiceValue(SichuanGameConfigIds.VARIANT_THREE_TILE_EXCHANGE)),
        ),
        GameConfigVariantDefinition(
            id = SichuanGameConfigIds.DISCARD_THREE_VARIANT,
            nameTranslationKey = SichuanGameConfigTranslationKeys.DISCARD_THREE_VARIANT,
            descriptionTranslationKey = SichuanGameConfigTranslationKeys.DISCARD_THREE_VARIANT_DESCRIPTION,
            identifyingValues = mapOf(SichuanGameConfigIds.VARIANT to GameConfigPresentationValue.ChoiceValue(SichuanGameConfigIds.VARIANT_DISCARD_THREE)),
            lockedFields = mapOf(
                SichuanGameConfigIds.SEVEN_PAIRS to lockedByDiscardThree(GameConfigPresentationValue.BooleanValue(false)),
                SichuanGameConfigIds.VOID_SUIT to lockedByDiscardThree(GameConfigPresentationValue.BooleanValue(true)),
                SichuanGameConfigIds.EXCHANGE_DIRECTION to NO_EXCHANGE_DIRECTION,
            ),
        ),
        GameConfigVariantDefinition(
            id = SichuanGameConfigIds.NO_EXCHANGE_VARIANT,
            nameTranslationKey = SichuanGameConfigTranslationKeys.NO_EXCHANGE_VARIANT,
            descriptionTranslationKey = SichuanGameConfigTranslationKeys.NO_EXCHANGE_VARIANT_DESCRIPTION,
            identifyingValues = mapOf(SichuanGameConfigIds.VARIANT to GameConfigPresentationValue.ChoiceValue(SichuanGameConfigIds.VARIANT_NO_EXCHANGE)),
            lockedFields = mapOf(SichuanGameConfigIds.EXCHANGE_DIRECTION to NO_EXCHANGE_DIRECTION),
        ),
    ),
    fields = listOf(
        choiceField(
            id = SichuanGameConfigIds.VARIANT,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.VARIANT,
            descriptionKey = SichuanGameConfigTranslationKeys.VARIANT_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(SichuanGameConfigIds.VARIANT_THREE_TILE_EXCHANGE, SichuanGameConfigTranslationKeys.OPTION_THREE_TILE_EXCHANGE, SichuanVariant.THREE_TILE_EXCHANGE),
                BuiltInGameConfigOption(SichuanGameConfigIds.VARIANT_DISCARD_THREE, SichuanGameConfigTranslationKeys.OPTION_DISCARD_THREE, SichuanVariant.DISCARD_THREE),
                BuiltInGameConfigOption(SichuanGameConfigIds.VARIANT_NO_EXCHANGE, SichuanGameConfigTranslationKeys.OPTION_NO_EXCHANGE, SichuanVariant.NO_EXCHANGE),
            ),
            read = { it.sichuan.variant },
            update = { config, variant -> config.withSichuan { copy(variant = variant) } },
        ),
        choiceField(
            id = SichuanGameConfigIds.GAME_LENGTH,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.GAME_LENGTH,
            descriptionKey = SichuanGameConfigTranslationKeys.GAME_LENGTH_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(SichuanGameConfigIds.GAME_LENGTH_1, SichuanGameConfigTranslationKeys.OPTION_ROUNDS_1, SichuanGameLength(totalRounds = 1)),
                BuiltInGameConfigOption(SichuanGameConfigIds.GAME_LENGTH_4, SichuanGameConfigTranslationKeys.OPTION_ROUNDS_4, SichuanGameLength(totalRounds = 4)),
                BuiltInGameConfigOption(SichuanGameConfigIds.GAME_LENGTH_8, SichuanGameConfigTranslationKeys.OPTION_ROUNDS_8, SichuanGameLength(totalRounds = 8)),
                BuiltInGameConfigOption(SichuanGameConfigIds.GAME_LENGTH_16, SichuanGameConfigTranslationKeys.OPTION_ROUNDS_16, SichuanGameLength(totalRounds = 16)),
            ),
            read = { it.sichuan.gameLength },
            update = { config, gameLength -> config.withSichuan { copy(gameLength = gameLength) } },
        ),
        choiceField(
            id = SichuanGameConfigIds.AFTER_WIN,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.AFTER_WIN,
            descriptionKey = SichuanGameConfigTranslationKeys.AFTER_WIN_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(SichuanGameConfigIds.AFTER_WIN_BLOOD_BATTLE, SichuanGameConfigTranslationKeys.OPTION_BLOOD_BATTLE, SichuanAfterWin.BLOOD_BATTLE),
                BuiltInGameConfigOption(SichuanGameConfigIds.AFTER_WIN_BLOOD_FLOW, SichuanGameConfigTranslationKeys.OPTION_BLOOD_FLOW, SichuanAfterWin.BLOOD_FLOW),
                BuiltInGameConfigOption(SichuanGameConfigIds.AFTER_WIN_ROUND_ENDS, SichuanGameConfigTranslationKeys.OPTION_ROUND_ENDS, SichuanAfterWin.ROUND_ENDS),
            ),
            read = { it.sichuan.afterWin },
            update = { config, afterWin -> config.withSichuan { copy(afterWin = afterWin) } },
        ),
        choiceField(
            id = SichuanGameConfigIds.EXCHANGE_DIRECTION,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.EXCHANGE_DIRECTION,
            descriptionKey = SichuanGameConfigTranslationKeys.EXCHANGE_DIRECTION_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(SichuanGameConfigIds.EXCHANGE_DIRECTION_RANDOM, SichuanGameConfigTranslationKeys.OPTION_RANDOM, SichuanExchangeDirection.RANDOM),
                BuiltInGameConfigOption(SichuanGameConfigIds.EXCHANGE_DIRECTION_NEXT, SichuanGameConfigTranslationKeys.OPTION_NEXT, SichuanExchangeDirection.NEXT_PLAYER),
                BuiltInGameConfigOption(SichuanGameConfigIds.EXCHANGE_DIRECTION_OPPOSITE, SichuanGameConfigTranslationKeys.OPTION_OPPOSITE, SichuanExchangeDirection.OPPOSITE_PLAYER),
                BuiltInGameConfigOption(SichuanGameConfigIds.EXCHANGE_DIRECTION_PREVIOUS, SichuanGameConfigTranslationKeys.OPTION_PREVIOUS, SichuanExchangeDirection.PREVIOUS_PLAYER),
            ),
            read = { it.sichuan.exchangeDirection },
            update = { config, direction -> config.withSichuan { copy(exchangeDirection = direction) } },
        ),
        boolField(
            id = SichuanGameConfigIds.VOID_SUIT,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.VOID_SUIT,
            descriptionKey = SichuanGameConfigTranslationKeys.VOID_SUIT_DESCRIPTION,
            read = { it.sichuan.voidSuit },
            update = { config, enabled -> config.withSichuan { copy(voidSuit = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.SEVEN_PAIRS,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.SEVEN_PAIRS,
            descriptionKey = SichuanGameConfigTranslationKeys.SEVEN_PAIRS_DESCRIPTION,
            read = { it.sichuan.sevenPairs },
            update = { config, enabled -> config.withSichuan { copy(sevenPairs = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.HEAVENLY_AND_EARTHLY_WINS,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.HEAVENLY_AND_EARTHLY_WINS,
            descriptionKey = SichuanGameConfigTranslationKeys.HEAVENLY_AND_EARTHLY_WINS_DESCRIPTION,
            read = { it.sichuan.heavenlyAndEarthlyWins },
            update = { config, enabled -> config.withSichuan { copy(heavenlyAndEarthlyWins = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.PASSED_WIN_RESTRICTION,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.PASSED_WIN_RESTRICTION,
            descriptionKey = SichuanGameConfigTranslationKeys.PASSED_WIN_RESTRICTION_DESCRIPTION,
            read = { it.sichuan.passedWinRestriction },
            update = { config, enabled -> config.withSichuan { copy(passedWinRestriction = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.KAN_TRANSFER,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.KAN_TRANSFER,
            descriptionKey = SichuanGameConfigTranslationKeys.KAN_TRANSFER_DESCRIPTION,
            read = { it.sichuan.kanTransfer },
            update = { config, enabled -> config.withSichuan { copy(kanTransfer = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.FLOWER_PIG_CHECK,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.FLOWER_PIG_CHECK,
            descriptionKey = SichuanGameConfigTranslationKeys.FLOWER_PIG_CHECK_DESCRIPTION,
            read = { it.sichuan.flowerPigCheck },
            update = { config, enabled -> config.withSichuan { copy(flowerPigCheck = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.NOT_READY_CHECK,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.NOT_READY_CHECK,
            descriptionKey = SichuanGameConfigTranslationKeys.NOT_READY_CHECK_DESCRIPTION,
            read = { it.sichuan.notReadyCheck },
            update = { config, enabled -> config.withSichuan { copy(notReadyCheck = enabled) } },
        ),
        boolField(
            id = SichuanGameConfigIds.KAN_REFUND,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.KAN_REFUND,
            descriptionKey = SichuanGameConfigTranslationKeys.KAN_REFUND_DESCRIPTION,
            read = { it.sichuan.kanRefundWhenNotReady },
            update = { config, enabled -> config.withSichuan { copy(kanRefundWhenNotReady = enabled) } },
        ),
        intField(
            id = SichuanGameConfigIds.BASE_SCORE,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.BASE_SCORE,
            descriptionKey = SichuanGameConfigTranslationKeys.BASE_SCORE_DESCRIPTION,
            minimum = 1,
            maximum = MAXIMUM_BASE_SCORE,
            read = { it.sichuan.scoreConfig.baseScore },
            update = { config, number -> config.withSichuanScore { copy(baseScore = number) } },
        ),
        intField(
            id = SichuanGameConfigIds.FAN_CAP,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.FAN_CAP,
            descriptionKey = SichuanGameConfigTranslationKeys.FAN_CAP_DESCRIPTION,
            minimum = 0,
            maximum = MAXIMUM_FAN_CAP,
            read = { it.sichuan.scoreConfig.fanCap },
            update = { config, number -> config.withSichuanScore { copy(fanCap = number) } },
        ),
        choiceField(
            id = SichuanGameConfigIds.SELF_DRAW_BONUS,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.SELF_DRAW_BONUS,
            descriptionKey = SichuanGameConfigTranslationKeys.SELF_DRAW_BONUS_DESCRIPTION,
            options = listOf(
                BuiltInGameConfigOption(SichuanGameConfigIds.SELF_DRAW_BONUS_ADD_BASE, SichuanGameConfigTranslationKeys.OPTION_ADD_BASE, SichuanSelfDrawBonus.ADD_BASE),
                BuiltInGameConfigOption(SichuanGameConfigIds.SELF_DRAW_BONUS_ADD_FAN, SichuanGameConfigTranslationKeys.OPTION_ADD_FAN, SichuanSelfDrawBonus.ADD_FAN),
            ),
            read = { it.sichuan.scoreConfig.selfDrawBonus },
            update = { config, bonus -> config.withSichuanScore { copy(selfDrawBonus = bonus) } },
        ),
        intField(
            id = SichuanGameConfigIds.INITIAL_SCORE,
            category = SCORE,
            nameKey = SichuanGameConfigTranslationKeys.INITIAL_SCORE,
            descriptionKey = SichuanGameConfigTranslationKeys.INITIAL_SCORE_DESCRIPTION,
            minimum = 0,
            maximum = MAXIMUM_INITIAL_SCORE,
            step = INITIAL_SCORE_STEP,
            read = { it.sichuan.scoreConfig.initialScore },
            update = { config, number -> config.withSichuanScore { copy(initialScore = number) } },
        ),
    ),
)

/** 棄三張與不換三張的玩法沒有換牌，方向固定為依骰子決定。 */
private val NO_EXCHANGE_DIRECTION = GameConfigLockedField(
    value = GameConfigPresentationValue.ChoiceValue(SichuanGameConfigIds.EXCHANGE_DIRECTION_RANDOM),
    reasonTranslationKey = SichuanGameConfigTranslationKeys.LOCKED_NO_EXCHANGE,
)

/**
 * 棄三張玩法固定的欄位值。
 *
 * @param value 固定的值。
 * @return 鎖定欄位。
 */
private fun lockedByDiscardThree(value: GameConfigPresentationValue): GameConfigLockedField = GameConfigLockedField(
    value = value,
    reasonTranslationKey = SichuanGameConfigTranslationKeys.LOCKED_BY_DISCARD_THREE,
)

/** 目前的四川麻將規則設定。 */
private val GameConfig.sichuan: SichuanRuleConfig get() = ruleConfig as SichuanRuleConfig

/** 將 [transform] 套用到四川麻將規則設定並回傳新的遊戲設定。 */
private fun GameConfig.withSichuan(transform: SichuanRuleConfig.() -> SichuanRuleConfig): GameConfig = copy(ruleConfig = sichuan.transform())

/** 透過 [withSichuan] 更新四川麻將計分設定。 */
private fun GameConfig.withSichuanScore(transform: SichuanScoreConfig.() -> SichuanScoreConfig): GameConfig = withSichuan { copy(scoreConfig = scoreConfig.transform()) }

/** 底分上限，讓封頂時的付款不超過分數範圍。 */
private const val MAXIMUM_BASE_SCORE: Int = 10_000

/** 封頂番數上限，讓付款不超過分數範圍。 */
private const val MAXIMUM_FAN_CAP: Int = 10

/** 起始分數上限。 */
private const val MAXIMUM_INITIAL_SCORE: Int = 10_000_000

/** 起始分數每次調整的量。 */
private const val INITIAL_SCORE_STEP: Int = 100
