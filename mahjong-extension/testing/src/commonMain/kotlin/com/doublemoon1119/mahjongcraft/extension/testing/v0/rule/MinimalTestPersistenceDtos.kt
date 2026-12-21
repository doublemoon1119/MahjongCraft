package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import kotlinx.serialization.Serializable

/**
 * 最簡測試規則設定的保存格式。
 *
 * @property roundCount 整場的局數。
 * @property paymentPerPlayer 自摸時每位其他玩家支付的點數。
 * @property initialScore 每位玩家的起始分數。
 * @property forcesDrawnTileDiscard 規則是否替每位玩家強制打開自動摸切。
 */
@Serializable
internal data class MinimalTestRuleConfigPersistenceDto(
    val roundCount: Int,
    val paymentPerPlayer: Int,
    val initialScore: Int,
    val forcesDrawnTileDiscard: Boolean,
)

/**
 * 最簡測試規則牌河的保存格式。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
internal data class MinimalTestDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)

/** 最簡測試規則流局原因的保存格式。 */
@Serializable
internal data object MinimalTestExhaustiveDrawReasonPersistenceDto

/**
 * 登記最簡測試規則的保存型別。
 *
 * @param registries 啟動期間尚未凍結的保存註冊表。
 */
internal fun registerMinimalTestPersistenceDtos(registries: PersistenceRegistrars) {
    registries.ruleConfigs.register(
        definition = PersistenceDtoDefinition(
            typeKey = MinimalTestRuleIds.RULE_CONFIG,
            domainClass = MinimalTestRuleConfig::class,
            serializer = MinimalTestRuleConfigPersistenceDto.serializer(),
            toDto = { MinimalTestRuleConfigPersistenceDto(roundCount = it.roundCount, paymentPerPlayer = it.paymentPerPlayer, initialScore = it.initialScore, forcesDrawnTileDiscard = it.forcesDrawnTileDiscard) },
            toDomain = { MinimalTestRuleConfig(roundCount = it.roundCount, paymentPerPlayer = it.paymentPerPlayer, initialScore = it.initialScore, forcesDrawnTileDiscard = it.forcesDrawnTileDiscard) },
        ),
    )
    registries.discardPiles.register(
        definition = PersistenceDtoDefinition(
            typeKey = MinimalTestRuleIds.DISCARD_PILE,
            domainClass = MinimalTestDiscardPile::class,
            serializer = MinimalTestDiscardPilePersistenceDto.serializer(),
            toDto = { pile, converter -> MinimalTestDiscardPilePersistenceDto(pile.entries.map { it.toPersistenceDto(converter.components) }) },
            toDomain = { dto, converter -> MinimalTestDiscardPile(dto.entries.map { it.toDomain(converter.components) }) },
        ),
    )
    registries.exhaustiveDrawReasons.register(
        definition = PersistenceDtoDefinition(
            typeKey = MinimalTestRuleIds.EXHAUSTIVE_DRAW,
            domainClass = MinimalTestExhaustiveDrawReason::class,
            serializer = MinimalTestExhaustiveDrawReasonPersistenceDto.serializer(),
            toDto = { MinimalTestExhaustiveDrawReasonPersistenceDto },
            toDomain = { MinimalTestExhaustiveDrawReason },
        ),
    )
}
