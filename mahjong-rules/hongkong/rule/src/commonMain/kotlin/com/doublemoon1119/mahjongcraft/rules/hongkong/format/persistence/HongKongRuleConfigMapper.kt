package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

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
