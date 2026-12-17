package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.ThreePlayerRiichiRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.ThreePlayerRiichiRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toThreePlayerRiichiDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [DebugAutoNorthRiichiRuleConfig] 的網路 DTO。
 *
 * @property base 三人日麻設定的網路 DTO。
 */
@Serializable
@SerialName("mahjongcraft:debug_auto_north_riichi/rule_config")
internal data class DebugAutoNorthRiichiRuleConfigDto(
    val base: ThreePlayerRiichiRuleConfigDto,
) : MahjongRuleConfigDto

/**
 * [DebugAutoNorthRiichiRuleConfig] 的 persistence DTO。
 *
 * @property base 三人日麻設定的 persistence DTO。
 */
@Serializable
internal data class DebugAutoNorthRiichiRuleConfigPersistenceDto(
    val base: ThreePlayerRiichiRuleConfigPersistenceDto,
)

/**
 * 登記開發用規則配置的網路格式。
 *
 * @param registries 網路 DTO registry 集合。
 */
fun registerDebugAutoNorthRiichiNetworkDtos(registries: NetworkDtoRegistrars) {
    registries.ruleConfig.register(
        definition = DtoDefinition(
            domainClass = DebugAutoNorthRiichiRuleConfig::class,
            dtoClass = DebugAutoNorthRiichiRuleConfigDto::class,
            serializer = DebugAutoNorthRiichiRuleConfigDto.serializer(),
            toDto = { value, converter -> DebugAutoNorthRiichiRuleConfigDto(value.base.toThreePlayerRiichiDto(converter)) },
            toDomain = { dto, converter -> DebugAutoNorthRiichiRuleConfig(dto.base.toDomain(converter)) },
        ),
    )
}

/**
 * 登記開發用規則配置的存檔格式。
 *
 * @param registries persistence registry 集合。
 */
fun registerDebugAutoNorthRiichiPersistenceDtos(registries: PersistenceRegistrars) {
    registries.ruleConfigs.register(
        definition = PersistenceDtoDefinition(
            typeKey = MahjongCraftMetadata.id("debug_auto_north_riichi/rule_config"),
            domainClass = DebugAutoNorthRiichiRuleConfig::class,
            serializer = DebugAutoNorthRiichiRuleConfigPersistenceDto.serializer(),
            toDto = { DebugAutoNorthRiichiRuleConfigPersistenceDto(it.base.toPersistenceDto()) },
            toDomain = { DebugAutoNorthRiichiRuleConfig(it.base.toDomain()) },
        ),
    )
}
