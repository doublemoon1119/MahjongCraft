package com.doublemoon1119.mahjongcraft.example.format

import com.doublemoon1119.mahjongcraft.example.action.ExamplePairingRevealHandCommand
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingGameLengthDto
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingRevealHandActionDto
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingRevealHandCommandDto
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingRuleConfigDto
import com.doublemoon1119.mahjongcraft.example.format.network.ExamplePairingScoreConfigDto
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingGameLength
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRevealHandAction
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingScoreConfig
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars

/**
 * 登記範例自己使用的網路型別，不修改本體的序列化清單。
 *
 * @param registries 啟動期間尚未凍結的網路註冊表。
 */
fun registerExampleNetworkDtos(registries: NetworkDtoRegistrars) {
    registries.ruleConfig.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingRuleConfig::class,
            dtoClass = ExamplePairingRuleConfigDto::class,
            serializer = ExamplePairingRuleConfigDto.serializer(),
            toDto = { it.toNetworkDto() },
            toDomain = { it.toDomain() },
        ),
    )
    registries.scoreConfig.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingScoreConfig::class,
            dtoClass = ExamplePairingScoreConfigDto::class,
            serializer = ExamplePairingScoreConfigDto.serializer(),
            toDto = { it.toNetworkDto() },
            toDomain = { it.toDomain() },
        ),
    )
    registries.gameLength.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingGameLength::class,
            dtoClass = ExamplePairingGameLengthDto::class,
            serializer = ExamplePairingGameLengthDto.serializer(),
            toDto = { it.toNetworkDto() },
            toDomain = { it.toDomain() },
        ),
    )

    registries.exhaustiveDrawReason.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingExhaustiveDrawReason::class,
            dtoClass = ExamplePairingExhaustiveDrawReasonDto::class,
            serializer = ExamplePairingExhaustiveDrawReasonDto.serializer(),
            toDto = { ExamplePairingExhaustiveDrawReasonDto },
            toDomain = { ExamplePairingExhaustiveDrawReason },
        ),
    )
    registries.extensionGameAction.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingRevealHandAction::class,
            dtoClass = ExamplePairingRevealHandActionDto::class,
            serializer = ExamplePairingRevealHandActionDto.serializer(),
            toDto = { ExamplePairingRevealHandActionDto },
            toDomain = { ExamplePairingRevealHandAction },
        ),
    )
    registries.extensionGameCommand.register(
        definition = DtoDefinition(
            domainClass = ExamplePairingRevealHandCommand::class,
            dtoClass = ExamplePairingRevealHandCommandDto::class,
            serializer = ExamplePairingRevealHandCommandDto.serializer(),
            toDto = { ExamplePairingRevealHandCommandDto },
            toDomain = { ExamplePairingRevealHandCommand },
        ),
    )
}
