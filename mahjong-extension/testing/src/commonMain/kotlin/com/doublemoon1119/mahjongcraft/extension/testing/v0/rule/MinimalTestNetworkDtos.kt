package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 最簡測試規則設定的網路格式。
 *
 * @property roundCount 整場的局數。
 * @property paymentPerPlayer 自摸時每位其他玩家支付的點數。
 * @property initialScore 每位玩家的起始分數。
 * @property forcesDrawnTileDiscard 規則是否替每位玩家強制打開自動摸切。
 */
@Serializable
@SerialName(MinimalTestRuleIds.RULE_CONFIG)
internal data class MinimalTestRuleConfigDto(
    val roundCount: Int,
    val paymentPerPlayer: Int,
    val initialScore: Int,
    val forcesDrawnTileDiscard: Boolean,
) : MahjongRuleConfigDto

/**
 * 最簡測試規則計分設定的網路格式。
 *
 * @property initialScore 每位玩家的起始分數。
 */
@Serializable
@SerialName(MinimalTestRuleIds.SCORE_CONFIG)
internal data class MinimalTestScoreConfigDto(val initialScore: Int) : ScoreConfigDto

/**
 * 最簡測試規則局數的網路格式。
 *
 * @property totalRounds 整場的局數。
 */
@Serializable
@SerialName(MinimalTestRuleIds.GAME_LENGTH)
internal data class MinimalTestGameLengthDto(val totalRounds: Int) : GameLengthDto

/** 最簡測試規則流局原因的網路格式。 */
@Serializable
@SerialName(MinimalTestRuleIds.EXHAUSTIVE_DRAW)
internal data object MinimalTestExhaustiveDrawReasonDto : ExhaustiveDrawReasonDto

/**
 * 登記最簡測試規則的網路型別。
 *
 * @param registries 啟動期間尚未凍結的網路註冊表。
 */
internal fun registerMinimalTestNetworkDtos(registries: NetworkDtoRegistrars) {
    registries.ruleConfig.register(
        definition = DtoDefinition(
            domainClass = MinimalTestRuleConfig::class,
            dtoClass = MinimalTestRuleConfigDto::class,
            serializer = MinimalTestRuleConfigDto.serializer(),
            toDto = { MinimalTestRuleConfigDto(roundCount = it.roundCount, paymentPerPlayer = it.paymentPerPlayer, initialScore = it.initialScore, forcesDrawnTileDiscard = it.forcesDrawnTileDiscard) },
            toDomain = { MinimalTestRuleConfig(roundCount = it.roundCount, paymentPerPlayer = it.paymentPerPlayer, initialScore = it.initialScore, forcesDrawnTileDiscard = it.forcesDrawnTileDiscard) },
        ),
    )
    registries.scoreConfig.register(
        definition = DtoDefinition(
            domainClass = MinimalTestScoreConfig::class,
            dtoClass = MinimalTestScoreConfigDto::class,
            serializer = MinimalTestScoreConfigDto.serializer(),
            toDto = { MinimalTestScoreConfigDto(it.initialScore) },
            toDomain = { MinimalTestScoreConfig(it.initialScore) },
        ),
    )
    registries.gameLength.register(
        definition = DtoDefinition(
            domainClass = MinimalTestGameLength::class,
            dtoClass = MinimalTestGameLengthDto::class,
            serializer = MinimalTestGameLengthDto.serializer(),
            toDto = { MinimalTestGameLengthDto(it.totalRounds) },
            toDomain = { MinimalTestGameLength(it.totalRounds) },
        ),
    )
    registries.exhaustiveDrawReason.register(
        definition = DtoDefinition(
            domainClass = MinimalTestExhaustiveDrawReason::class,
            dtoClass = MinimalTestExhaustiveDrawReasonDto::class,
            serializer = MinimalTestExhaustiveDrawReasonDto.serializer(),
            toDto = { MinimalTestExhaustiveDrawReasonDto },
            toDomain = { MinimalTestExhaustiveDrawReason },
        ),
    )
}
