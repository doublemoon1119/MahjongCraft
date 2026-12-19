package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain as toRuleDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto as toRuleDto

/**
 * 將四川麻將規則設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun SichuanRuleConfig.toSichuanDto(): SichuanRuleConfigDto = SichuanRuleConfigDto(
    exchangeThree = exchangeThree,
    afterWin = afterWin.toDto(),
    voidSuit = voidSuit,
    sevenPairs = sevenPairs,
    heavenlyAndEarthlyWins = heavenlyAndEarthlyWins,
    exchangeDirection = exchangeDirection.toDto(),
    kanTransfer = kanTransfer,
    kanRefundWhenNotReady = kanRefundWhenNotReady,
    flowerPigCheck = flowerPigCheck,
    notReadyCheck = notReadyCheck,
    passedWinRestriction = passedWinRestriction,
    freeDiscardAfterWin = freeDiscardAfterWin,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = scoreConfig.toSichuanDto(),
    gameLength = gameLength.toSichuanDto(),
    multiRonPolicy = multiRonPolicy.toRuleDto(),
)

/**
 * 將四川麻將規則設定 DTO 還原為規則設定。
 *
 * @return 轉換後的資料。
 */
fun SichuanRuleConfigDto.toDomain(): SichuanRuleConfig = SichuanRuleConfig(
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
    scoreConfig = scoreConfig.toDomain(),
    gameLength = gameLength.toDomain(),
    multiRonPolicy = multiRonPolicy.toRuleDomain(),
)

/**
 * 將四川麻將計分設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun SichuanScoreConfig.toSichuanDto(): SichuanScoreConfigDto = SichuanScoreConfigDto(
    baseScore = baseScore,
    fanCap = fanCap,
    selfDrawBonus = selfDrawBonus.toDto(),
    initialScore = initialScore,
)

/**
 * 將四川麻將計分設定 DTO 還原為計分設定。
 *
 * @return 轉換後的資料。
 */
fun SichuanScoreConfigDto.toDomain(): SichuanScoreConfig = SichuanScoreConfig(
    baseScore = baseScore,
    fanCap = fanCap,
    selfDrawBonus = selfDrawBonus.toDomain(),
    initialScore = initialScore,
)

/**
 * 將四川麻將局數轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun SichuanGameLength.toSichuanDto(): SichuanGameLengthDto = SichuanGameLengthDto(totalRounds = totalRounds)

/**
 * 將四川麻將局數 DTO 還原為局數。
 *
 * @return 轉換後的資料。
 */
fun SichuanGameLengthDto.toDomain(): SichuanGameLength = SichuanGameLength(totalRounds = totalRounds)
