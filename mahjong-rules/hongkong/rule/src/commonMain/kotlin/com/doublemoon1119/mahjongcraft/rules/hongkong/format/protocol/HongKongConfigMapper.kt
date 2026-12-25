package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig

/**
 * 將香港麻將規則設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun HongKongRuleConfig.toHongKongDto(): HongKongRuleConfigDto = HongKongRuleConfigDto(
    useFlowerTiles = useFlowerTiles,
    multipleWinners = multipleWinners,
    liability = liability,
    dealerRepeats = dealerRepeats,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toHongKongDto(),
    scoreConfig = scoreConfig.toHongKongDto(),
)

/**
 * 將香港麻將規則設定 DTO 還原為規則設定。
 *
 * @return 轉換後的資料。
 */
fun HongKongRuleConfigDto.toDomain(): HongKongRuleConfig = HongKongRuleConfig(
    useFlowerTiles = useFlowerTiles,
    multipleWinners = multipleWinners,
    liability = liability,
    dealerRepeats = dealerRepeats,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toDomain(),
    scoreConfig = scoreConfig.toDomain(),
)

/**
 * 將計分設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun HongKongScoreConfig.toHongKongDto(): HongKongScoreConfigDto = HongKongScoreConfigDto(
    discardPayment = when (discardPayment) {
        HongKongDiscardPayment.DiscarderOnly -> HongKongDiscardPaymentDto.DISCARDER_ONLY
        HongKongDiscardPayment.Shared -> HongKongDiscardPaymentDto.SHARED
    },
    pointScale = when (pointScale) {
        HongKongPointScale.HalfSpicy -> HongKongPointScaleDto.HALF_SPICY
        HongKongPointScale.FullSpicy -> HongKongPointScaleDto.FULL_SPICY
    },
)

/**
 * 將計分設定 DTO 還原為計分設定。
 *
 * @return 轉換後的資料。
 */
fun HongKongScoreConfigDto.toDomain(): HongKongScoreConfig = HongKongScoreConfig(
    discardPayment = when (discardPayment) {
        HongKongDiscardPaymentDto.DISCARDER_ONLY -> HongKongDiscardPayment.DiscarderOnly
        HongKongDiscardPaymentDto.SHARED -> HongKongDiscardPayment.Shared
    },
    pointScale = when (pointScale) {
        HongKongPointScaleDto.HALF_SPICY -> HongKongPointScale.HalfSpicy
        HongKongPointScaleDto.FULL_SPICY -> HongKongPointScale.FullSpicy
    },
)

/**
 * 將對局長度轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun HongKongGameLength.toHongKongDto(): HongKongGameLengthDto = HongKongGameLengthDto(
    value = when (this) {
        HongKongGameLength.OneGame -> HongKongGameLengthValueDto.ONE_GAME
        HongKongGameLength.OneWind -> HongKongGameLengthValueDto.ONE_WIND
        HongKongGameLength.TwoWinds -> HongKongGameLengthValueDto.TWO_WINDS
        HongKongGameLength.FourWinds -> HongKongGameLengthValueDto.FOUR_WINDS
    },
)

/**
 * 將對局長度 DTO 還原為規則設定值。
 *
 * @return 轉換後的資料。
 */
fun HongKongGameLengthDto.toDomain(): HongKongGameLength = when (value) {
    HongKongGameLengthValueDto.ONE_GAME -> HongKongGameLength.OneGame
    HongKongGameLengthValueDto.ONE_WIND -> HongKongGameLength.OneWind
    HongKongGameLengthValueDto.TWO_WINDS -> HongKongGameLength.TwoWinds
    HongKongGameLengthValueDto.FOUR_WINDS -> HongKongGameLength.FourWinds
}
