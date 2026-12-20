package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig

/**
 * 將四川麻將規則設定轉為 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun SichuanRuleConfig.toPersistenceDto(): SichuanRuleConfigPersistenceDto = SichuanRuleConfigPersistenceDto(
    exchangeThree = exchangeThree,
    afterWin = afterWin.toPersistenceDto(),
    voidSuit = voidSuit,
    sevenPairs = sevenPairs,
    heavenlyAndEarthlyWins = heavenlyAndEarthlyWins,
    exchangeDirection = exchangeDirection.toPersistenceDto(),
    kanTransfer = kanTransfer,
    kanRefundWhenNotReady = kanRefundWhenNotReady,
    flowerPigCheck = flowerPigCheck,
    notReadyCheck = notReadyCheck,
    passedWinRestriction = passedWinRestriction,
    freeDiscardAfterWin = freeDiscardAfterWin,
    minimumWinConstraint = minimumWinConstraint,
    baseScore = scoreConfig.baseScore,
    fanCap = scoreConfig.fanCap,
    selfDrawBonus = scoreConfig.selfDrawBonus.toPersistenceDto(),
    initialScore = scoreConfig.initialScore,
    totalRounds = gameLength.totalRounds,
    multiRonPolicy = multiRonPolicy.toPersistenceDto(),
)

/**
 * 將四川麻將規則 persistence DTO 還原為規則設定。
 *
 * @return 轉換後的結果。
 */
fun SichuanRuleConfigPersistenceDto.toDomain(): SichuanRuleConfig = SichuanRuleConfig(
    exchangeThree = exchangeThree,
    afterWin = afterWin.toDomain(),
    voidSuit = voidSuit,
    sevenPairs = sevenPairs,
    heavenlyAndEarthlyWins = heavenlyAndEarthlyWins,
    exchangeDirection = exchangeDirection.toDomain(),
    kanTransfer = kanTransfer,
    kanRefundWhenNotReady = kanRefundWhenNotReady,
    flowerPigCheck = flowerPigCheck,
    notReadyCheck = notReadyCheck,
    passedWinRestriction = passedWinRestriction,
    freeDiscardAfterWin = freeDiscardAfterWin,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = SichuanScoreConfig(
        baseScore = baseScore,
        fanCap = fanCap,
        selfDrawBonus = selfDrawBonus.toDomain(),
        initialScore = initialScore,
    ),
    gameLength = SichuanGameLength(totalRounds = totalRounds),
    multiRonPolicy = multiRonPolicy.toDomain(),
)
