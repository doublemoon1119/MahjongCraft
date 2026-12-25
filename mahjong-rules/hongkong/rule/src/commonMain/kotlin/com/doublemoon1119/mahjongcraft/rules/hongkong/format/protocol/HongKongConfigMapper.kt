package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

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
