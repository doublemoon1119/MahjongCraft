package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.RULE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.SCORE
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.boolField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.categories
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.choiceField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields.intField
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanGameConfigTranslationKeys

/**
 * 四川麻將設定畫面的 schema。共用流程欄位由 registry 登記時附加。
 *
 * 沒有開啟換三張時，換牌方向停用並寫出原因。
 */
internal fun sichuanGameConfigPresentation(): GameConfigPresentationDefinition = GameConfigPresentationDefinition(
    ruleModuleId = SichuanRuleModuleIds.SICHUAN,
    descriptionTranslationKey = SichuanGameConfigTranslationKeys.DESCRIPTION,
    selectable = true,
    defaultRuleConfig = ::SichuanRuleConfig,
    categories = categories(),
    fields = listOf(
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
        boolField(
            id = SichuanGameConfigIds.FREE_DISCARD_AFTER_WIN,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.FREE_DISCARD_AFTER_WIN,
            descriptionKey = SichuanGameConfigTranslationKeys.FREE_DISCARD_AFTER_WIN_DESCRIPTION,
            read = { it.sichuan.freeDiscardAfterWin },
            update = { config, enabled -> config.withSichuan { copy(freeDiscardAfterWin = enabled) } },
        ).copy(
            isEnabled = { it.sichuan.afterWin == SichuanAfterWin.BLOOD_FLOW },
            disabledReasonTranslationKey = SichuanGameConfigTranslationKeys.FREE_DISCARD_AFTER_WIN_DISABLED,
        ),
        boolField(
            id = SichuanGameConfigIds.EXCHANGE_THREE,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.EXCHANGE_THREE,
            descriptionKey = SichuanGameConfigTranslationKeys.EXCHANGE_THREE_DESCRIPTION,
            read = { it.sichuan.exchangeThree },
            update = { config, enabled -> config.withSichuan { copy(exchangeThree = enabled) } },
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
        ).copy(
            isEnabled = { it.sichuan.exchangeThree },
            disabledReasonTranslationKey = SichuanGameConfigTranslationKeys.EXCHANGE_DIRECTION_DISABLED,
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
        intField(
            id = SichuanGameConfigIds.MINIMUM_FAN,
            category = RULE,
            nameKey = SichuanGameConfigTranslationKeys.MINIMUM_FAN,
            descriptionKey = SichuanGameConfigTranslationKeys.MINIMUM_FAN_DESCRIPTION,
            minimum = 0,
            maximum = MAXIMUM_FAN_CAP,
            read = { it.sichuan.minimumWinConstraint },
            // 最低番數不超過封頂番數，超過時以封頂番數為準。
            update = { config, number -> config.withSichuan { copy(minimumWinConstraint = minOf(number, scoreConfig.fanCap)) } },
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
            // 封頂調到最低番數以下時，最低番數跟著降到封頂番數。
            update = { config, number ->
                config.withSichuan { copy(minimumWinConstraint = minOf(minimumWinConstraint, number), scoreConfig = scoreConfig.copy(fanCap = number)) }
            },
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
