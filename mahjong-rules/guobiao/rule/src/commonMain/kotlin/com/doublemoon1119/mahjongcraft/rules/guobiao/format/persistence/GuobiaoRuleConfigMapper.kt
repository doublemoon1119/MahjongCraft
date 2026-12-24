package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig

/**
 * 將國標麻將規則設定轉為 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun GuobiaoRuleConfig.toPersistenceDto(): GuobiaoRuleConfigPersistenceDto = GuobiaoRuleConfigPersistenceDto(
    useFlowerTiles = useFlowerTiles,
    optionalFlowerReplacement = optionalFlowerReplacement,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toPersistenceDto(),
)

/**
 * 將國標麻將規則 persistence DTO 還原為規則設定。
 *
 * @return 轉換後的結果。
 */
fun GuobiaoRuleConfigPersistenceDto.toDomain(): GuobiaoRuleConfig = GuobiaoRuleConfig(
    useFlowerTiles = useFlowerTiles,
    optionalFlowerReplacement = optionalFlowerReplacement,
    minimumWinConstraint = minimumWinConstraint,
    gameLength = gameLength.toDomain(),
)

/** 將對局長度轉為 persistence DTO。 */
private fun GuobiaoGameLength.toPersistenceDto(): GuobiaoGameLengthPersistenceDto = when (this) {
    GuobiaoGameLength.OneGame -> GuobiaoGameLengthPersistenceDto.ONE_GAME
    GuobiaoGameLength.OneWind -> GuobiaoGameLengthPersistenceDto.ONE_WIND
    GuobiaoGameLength.TwoWinds -> GuobiaoGameLengthPersistenceDto.TWO_WINDS
    GuobiaoGameLength.FourWinds -> GuobiaoGameLengthPersistenceDto.FOUR_WINDS
}

/** 將 persistence DTO 還原為對局長度。 */
private fun GuobiaoGameLengthPersistenceDto.toDomain(): GuobiaoGameLength = when (this) {
    GuobiaoGameLengthPersistenceDto.ONE_GAME -> GuobiaoGameLength.OneGame
    GuobiaoGameLengthPersistenceDto.ONE_WIND -> GuobiaoGameLength.OneWind
    GuobiaoGameLengthPersistenceDto.TWO_WINDS -> GuobiaoGameLength.TwoWinds
    GuobiaoGameLengthPersistenceDto.FOUR_WINDS -> GuobiaoGameLength.FourWinds
}
