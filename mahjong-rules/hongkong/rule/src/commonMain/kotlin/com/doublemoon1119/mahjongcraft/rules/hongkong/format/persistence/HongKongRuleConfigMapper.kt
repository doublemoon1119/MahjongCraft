package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig

/**
 * 將香港麻將規則設定轉為 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun HongKongRuleConfig.toPersistenceDto(): HongKongRuleConfigPersistenceDto = HongKongRuleConfigPersistenceDto(
    useFlowerTiles = useFlowerTiles,
    multipleWinners = multipleWinners,
    liability = liability,
    dealerRepeats = dealerRepeats,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toPersistenceDto(),
    discardPayment = scoreConfig.discardPayment.toPersistenceDto(),
    pointScale = scoreConfig.pointScale.toPersistenceDto(),
)

/**
 * 將香港麻將規則 persistence DTO 還原為規則設定。
 *
 * @return 轉換後的結果。
 */
fun HongKongRuleConfigPersistenceDto.toDomain(): HongKongRuleConfig = HongKongRuleConfig(
    useFlowerTiles = useFlowerTiles,
    multipleWinners = multipleWinners,
    liability = liability,
    dealerRepeats = dealerRepeats,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toDomain(),
    scoreConfig = HongKongScoreConfig(discardPayment = discardPayment.toDomain(), pointScale = pointScale.toDomain()),
)

/** 將對局長度轉為 persistence DTO。 */
private fun HongKongGameLength.toPersistenceDto(): HongKongGameLengthPersistenceDto = when (this) {
    HongKongGameLength.OneGame -> HongKongGameLengthPersistenceDto.ONE_GAME
    HongKongGameLength.OneWind -> HongKongGameLengthPersistenceDto.ONE_WIND
    HongKongGameLength.TwoWinds -> HongKongGameLengthPersistenceDto.TWO_WINDS
    HongKongGameLength.FourWinds -> HongKongGameLengthPersistenceDto.FOUR_WINDS
}

/** 將 persistence DTO 還原為對局長度。 */
private fun HongKongGameLengthPersistenceDto.toDomain(): HongKongGameLength = when (this) {
    HongKongGameLengthPersistenceDto.ONE_GAME -> HongKongGameLength.OneGame
    HongKongGameLengthPersistenceDto.ONE_WIND -> HongKongGameLength.OneWind
    HongKongGameLengthPersistenceDto.TWO_WINDS -> HongKongGameLength.TwoWinds
    HongKongGameLengthPersistenceDto.FOUR_WINDS -> HongKongGameLength.FourWinds
}

/** 將出銃付法轉為 persistence DTO。 */
private fun HongKongDiscardPayment.toPersistenceDto(): HongKongDiscardPaymentPersistenceDto = when (this) {
    HongKongDiscardPayment.DiscarderOnly -> HongKongDiscardPaymentPersistenceDto.DISCARDER_ONLY
    HongKongDiscardPayment.Shared -> HongKongDiscardPaymentPersistenceDto.SHARED
}

/** 將 persistence DTO 還原為出銃付法。 */
private fun HongKongDiscardPaymentPersistenceDto.toDomain(): HongKongDiscardPayment = when (this) {
    HongKongDiscardPaymentPersistenceDto.DISCARDER_ONLY -> HongKongDiscardPayment.DiscarderOnly
    HongKongDiscardPaymentPersistenceDto.SHARED -> HongKongDiscardPayment.Shared
}

/** 將番數倍率轉為 persistence DTO。 */
private fun HongKongPointScale.toPersistenceDto(): HongKongPointScalePersistenceDto = when (this) {
    HongKongPointScale.HalfSpicy -> HongKongPointScalePersistenceDto.HALF_SPICY
    HongKongPointScale.FullSpicy -> HongKongPointScalePersistenceDto.FULL_SPICY
}

/** 將 persistence DTO 還原為番數倍率。 */
private fun HongKongPointScalePersistenceDto.toDomain(): HongKongPointScale = when (this) {
    HongKongPointScalePersistenceDto.HALF_SPICY -> HongKongPointScale.HalfSpicy
    HongKongPointScalePersistenceDto.FULL_SPICY -> HongKongPointScale.FullSpicy
}
