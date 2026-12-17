package com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanScoreConfig
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain as toRuleDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto as toRuleDto

/**
 * 將台灣麻將規則設定轉為網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun TaiwanRuleConfig.toTaiwanDto(registries: NetworkDtoConverter): TaiwanRuleConfigDto = TaiwanRuleConfigDto(
    initialHandSize = initialHandSize,
    reservedTileCount = reservedTileCount,
    scoreConfig = scoreConfig.toTaiwanDto(),
    gameLength = gameLength.toRuleDto(registries),
    minimumWinConstraint = minimumWinConstraint,
    minPlayers = minPlayers,
    maxPlayers = maxPlayers,
    multiRonPolicy = multiRonPolicy.toRuleDto(),
    useFlowerTiles = useFlowerTiles,
    fourWindsAbortiveDraw = fourWindsAbortiveDraw,
    kanClearsPassedWin = kanClearsPassedWin,
    generalReadyDeclaration = generalReadyDeclaration,
    paoLiability = paoLiability,
    revealsClosedKanTiles = revealsClosedKanTiles,
)

/**
 * 將台灣麻將規則設定 DTO 還原為領域資料。固定的起始手牌、王牌與玩家人數使用規則值。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun TaiwanRuleConfigDto.toDomain(registries: NetworkDtoConverter): TaiwanRuleConfig = TaiwanRuleConfig(
    useFlowerTiles = useFlowerTiles,
    fourWindsAbortiveDraw = fourWindsAbortiveDraw,
    kanClearsPassedWin = kanClearsPassedWin,
    generalReadyDeclaration = generalReadyDeclaration,
    paoLiability = paoLiability,
    minimumWinConstraint = minimumWinConstraint,
    scoreConfig = scoreConfig.toDomain(),
    gameLength = requireNotNull(gameLength.toRuleDomain(registries) as? TaiwanGameLength) { "Taiwan config requires a taiwan game length" },
    multiRonPolicy = multiRonPolicy.toRuleDomain(),
)

/**
 * 將台灣麻將計分設定轉為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun TaiwanScoreConfig.toTaiwanDto(): TaiwanScoreConfigDto = TaiwanScoreConfigDto(
    baseScore = baseScore,
    pointPerTai = pointPerTai,
    initialScore = initialScore,
    bustThreshold = bustThreshold,
)

/**
 * 將台灣麻將計分設定 DTO 還原為領域資料。
 *
 * @return 轉換後的資料。
 */
fun TaiwanScoreConfigDto.toDomain(): TaiwanScoreConfig = TaiwanScoreConfig(
    baseScore = baseScore,
    pointPerTai = pointPerTai,
    initialScore = initialScore,
    bustThreshold = bustThreshold,
)
