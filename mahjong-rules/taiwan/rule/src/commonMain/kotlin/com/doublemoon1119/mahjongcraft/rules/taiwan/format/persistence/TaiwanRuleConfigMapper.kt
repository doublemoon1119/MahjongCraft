package com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanScoreConfig

/**
 * 將台麻規則設定與 persistence DTO 互相轉換。
 *
 * @return 轉換後的結果。
 */
fun TaiwanRuleConfig.toPersistenceDto(): TaiwanRuleConfigPersistenceDto = TaiwanRuleConfigPersistenceDto(
    useFlowerTiles = useFlowerTiles,
    fourWindsAbortiveDraw = fourWindsAbortiveDraw,
    kanClearsPassedWin = kanClearsPassedWin,
    generalReadyDeclaration = generalReadyDeclaration,
    paoLiability = paoLiability,
    minimumWinConstraint = minimumWinConstraint,
    baseScore = scoreConfig.baseScore,
    pointPerTai = scoreConfig.pointPerTai,
    initialScore = scoreConfig.initialScore,
    bustThreshold = scoreConfig.bustThreshold,
    gameLength = gameLength.toPersistenceDto(),
    multiRonPolicy = multiRonPolicy.toPersistenceDto(),
)

/**
 * 將台麻規則 persistence DTO 還原成領域設定。
 *
 * @return 轉換後的結果。
 */
fun TaiwanRuleConfigPersistenceDto.toDomain(): TaiwanRuleConfig = TaiwanRuleConfig(
    useFlowerTiles = useFlowerTiles,
    fourWindsAbortiveDraw = fourWindsAbortiveDraw,
    kanClearsPassedWin = kanClearsPassedWin,
    generalReadyDeclaration = generalReadyDeclaration,
    paoLiability = paoLiability,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = TaiwanScoreConfig(baseScore, pointPerTai, initialScore, bustThreshold),
    gameLength = gameLength.toDomain(),
    multiRonPolicy = multiRonPolicy.toDomain(),
)

/** 將台麻對局長度轉為持久化 DTO。 */
private fun TaiwanGameLength.toPersistenceDto(): TaiwanGameLengthPersistenceDto = when (this) {
    TaiwanGameLength.OneGame -> TaiwanGameLengthPersistenceDto.ONE_GAME
    TaiwanGameLength.East -> TaiwanGameLengthPersistenceDto.EAST
    TaiwanGameLength.TwoWinds -> TaiwanGameLengthPersistenceDto.TWO_WINDS
    TaiwanGameLength.FourWinds -> TaiwanGameLengthPersistenceDto.FOUR_WINDS
}

/** 將持久化 DTO 還原為台麻對局長度。 */
private fun TaiwanGameLengthPersistenceDto.toDomain(): TaiwanGameLength = when (this) {
    TaiwanGameLengthPersistenceDto.ONE_GAME -> TaiwanGameLength.OneGame
    TaiwanGameLengthPersistenceDto.EAST -> TaiwanGameLength.East
    TaiwanGameLengthPersistenceDto.TWO_WINDS -> TaiwanGameLength.TwoWinds
    TaiwanGameLengthPersistenceDto.FOUR_WINDS -> TaiwanGameLength.FourWinds
}
