package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig

/**
 * 將日麻規則設定與 persistence DTO 互相轉換。
 *
 * @return 轉換後的結果。
 */
fun RiichiRuleConfig.toPersistenceDto(): RiichiRuleConfigPersistenceDto = RiichiRuleConfigPersistenceDto(
    redDoraCount = redDoraCount,
    allowOpenTanyao = allowOpenTanyao,
    useLocalYaku = useLocalYaku,
    minimumWinConstraint = minimumWinConstraint,
    initialScore = scoreConfig.initialScore,
    bustThreshold = scoreConfig.bustThreshold,
    minPointsToWin = scoreConfig.minPointsToWin,
    notenPenaltyUnit = scoreConfig.notenPenaltyUnit,
    gameLength = gameLength.toPersistenceDto(),
    multiRonPolicy = multiRonPolicy.toPersistenceDto(),
    transparentTiles = transparentTiles,
    buildsWall = buildsWall,
    paoLiability = paoLiability,
)

/**
 * 將日麻規則 persistence DTO 還原成領域設定。
 *
 * @return 轉換後的結果。
 */
fun RiichiRuleConfigPersistenceDto.toDomain(): RiichiRuleConfig = RiichiRuleConfig(
    redDoraCount = redDoraCount,
    allowOpenTanyao = allowOpenTanyao,
    useLocalYaku = useLocalYaku,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = RiichiScoreConfig(initialScore, bustThreshold, minPointsToWin, notenPenaltyUnit),
    gameLength = gameLength.toDomain(),
    multiRonPolicy = multiRonPolicy.toDomain(),
    transparentTiles = transparentTiles,
    buildsWall = buildsWall,
    paoLiability = paoLiability,
)

/**
 * 將三人日麻規則設定與 persistence DTO 互相轉換。
 *
 * @return 轉換後的結果。
 */
fun ThreePlayerRiichiRuleConfig.toPersistenceDto(): ThreePlayerRiichiRuleConfigPersistenceDto = ThreePlayerRiichiRuleConfigPersistenceDto(
    redDoraCount = redDoraCount,
    allowOpenTanyao = allowOpenTanyao,
    useLocalYaku = useLocalYaku,
    minimumWinConstraint = minimumWinConstraint,
    initialScore = scoreConfig.initialScore,
    bustThreshold = scoreConfig.bustThreshold,
    minPointsToWin = scoreConfig.minPointsToWin,
    notenPenaltyUnit = scoreConfig.notenPenaltyUnit,
    gameLength = gameLength.toPersistenceDto(),
    multiRonPolicy = multiRonPolicy.toPersistenceDto(),
    transparentTiles = transparentTiles,
    buildsWall = buildsWall,
    paoLiability = paoLiability,
)

/**
 * 將三人日麻規則 persistence DTO 還原成領域設定。
 *
 * @return 轉換後的結果。
 */
fun ThreePlayerRiichiRuleConfigPersistenceDto.toDomain(): ThreePlayerRiichiRuleConfig = ThreePlayerRiichiRuleConfig(
    redDoraCount = redDoraCount,
    allowOpenTanyao = allowOpenTanyao,
    useLocalYaku = useLocalYaku,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = RiichiScoreConfig(initialScore, bustThreshold, minPointsToWin, notenPenaltyUnit),
    gameLength = gameLength.toDomain(),
    multiRonPolicy = multiRonPolicy.toDomain(),
    transparentTiles = transparentTiles,
    buildsWall = buildsWall,
    paoLiability = paoLiability,
)

/** 將日麻對局長度轉為持久化 DTO。 */
private fun RiichiGameLength.toPersistenceDto(): RiichiGameLengthPersistenceDto = when (this) {
    RiichiGameLength.OneGame -> RiichiGameLengthPersistenceDto.ONE_GAME
    RiichiGameLength.East -> RiichiGameLengthPersistenceDto.EAST
    RiichiGameLength.TwoWinds -> RiichiGameLengthPersistenceDto.TWO_WINDS
}

/** 將持久化 DTO 還原為日麻對局長度。 */
private fun RiichiGameLengthPersistenceDto.toDomain(): RiichiGameLength = when (this) {
    RiichiGameLengthPersistenceDto.ONE_GAME -> RiichiGameLength.OneGame
    RiichiGameLengthPersistenceDto.EAST -> RiichiGameLength.East
    RiichiGameLengthPersistenceDto.TWO_WINDS -> RiichiGameLength.TwoWinds
}
