package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig

/**
 * 將國標麻將規則設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun GuobiaoRuleConfig.toGuobiaoDto(): GuobiaoRuleConfigDto = GuobiaoRuleConfigDto(
    useFlowerTiles = useFlowerTiles,
    optionalFlowerReplacement = optionalFlowerReplacement,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toGuobiaoDto(),
)

/**
 * 將國標麻將規則設定 DTO 還原為規則設定。
 *
 * @return 轉換後的資料。
 */
fun GuobiaoRuleConfigDto.toDomain(): GuobiaoRuleConfig = GuobiaoRuleConfig(
    useFlowerTiles = useFlowerTiles,
    optionalFlowerReplacement = optionalFlowerReplacement,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toDomain(),
)

/**
 * 將對局長度轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun GuobiaoGameLength.toGuobiaoDto(): GuobiaoGameLengthDto = GuobiaoGameLengthDto(
    value = when (this) {
        GuobiaoGameLength.OneGame -> GuobiaoGameLengthValueDto.ONE_GAME
        GuobiaoGameLength.OneWind -> GuobiaoGameLengthValueDto.ONE_WIND
        GuobiaoGameLength.TwoWinds -> GuobiaoGameLengthValueDto.TWO_WINDS
        GuobiaoGameLength.FourWinds -> GuobiaoGameLengthValueDto.FOUR_WINDS
    },
)

/**
 * 將對局長度 DTO 還原為規則設定值。
 *
 * @return 轉換後的資料。
 */
fun GuobiaoGameLengthDto.toDomain(): GuobiaoGameLength = when (value) {
    GuobiaoGameLengthValueDto.ONE_GAME -> GuobiaoGameLength.OneGame
    GuobiaoGameLengthValueDto.ONE_WIND -> GuobiaoGameLength.OneWind
    GuobiaoGameLengthValueDto.TWO_WINDS -> GuobiaoGameLength.TwoWinds
    GuobiaoGameLengthValueDto.FOUR_WINDS -> GuobiaoGameLength.FourWinds
}
