package com.doublemoon1119.mahjongcraft.rules.riichi.extension

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.ExtensionGameActionAiRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.GameEventPublicMarkerResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.GameEventPublicMarkerResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.PlayerStatisticsItemRegistrar
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.WinCelebrationCueResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameActionCommandFactoryDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandler
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandlerDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameActionCommandFactoryRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameCommandExecutorRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.PostActionExhaustiveDrawResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.PostReactionRoundOutcomeResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentViewPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.persistence.component.ComponentIntPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.ComponentUnitPersistenceDto
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.riichi.ai.RiichiDeclarationAiHandler
import com.doublemoon1119.mahjongcraft.rules.riichi.ai.RiichiOpponentModel
import com.doublemoon1119.mahjongcraft.rules.riichi.ai.RiichiPullNorthAiHandler
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiGameCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiPullNorthCommand
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.DeclareRiichiUseCase
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiGameEventPublicMarkerResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiNagashiManganOutcomeResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiSuuchaRiichiResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiSuufonRendaResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiSuukanNagareResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.server.RiichiWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiDeclarationPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiExhaustiveDrawReasonPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiExhaustiveDrawReasonPersistenceValue
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiGameActionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiPaoLiabilityPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiPersistenceKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiPullNorthActionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.RiichiWallProgressPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.ThreePlayerRiichiRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiDeclarationViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiDoraIndicatorViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiGameActionDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiGameCommandDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiGameLengthDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiPaoLiabilityViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiPermanentFuritenViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiPotPointsViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiPullNorthActionDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiPullNorthCommandDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiRedDoraViewDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.RiichiScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.ThreePlayerRiichiRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toRiichiDto
import com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol.toThreePlayerRiichiDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.registerRiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponentViews
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.registerRiichiTileComponents
import kotlin.uuid.Uuid

/**
 * 隨 MahjongCraft 發布的日麻 extension（四人與三人）。
 *
 * 日麻在平台無關層的所有登記都寫在這裡，透過與第三方相同的 [MahjongExtension] 回呼登記，包含：
 *
 * - 規則模組，以及赤寶牌等牌張特性。
 * - 規則設定與規則狀態的網路及存檔格式、牌譜牌河格式、立直等擴充動作的格式。
 * - AI 與命令處理、對手模型。
 * - 途中流局與流局滿貫判定、胡牌詳情，以及役滿演出提示。
 */
object RiichiMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("riichi")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(MahjongModuleDefinition(RiichiRuleConfig::class, RiichiRuleModuleIds.RIICHI) { config, id -> RiichiRuleModule(id, config) })
        registry.register(
            definition = MahjongModuleDefinition(ThreePlayerRiichiRuleConfig::class, RiichiRuleModuleIds.THREE_PLAYER) { config, id ->
                ThreePlayerRiichiRuleModule(id, config)
            },
        )
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        registry.register(WinCelebrationCueResolverDefinition(RiichiRuleModuleIds.RIICHI, RiichiWinCelebrationCueResolver))
        registry.register(WinCelebrationCueResolverDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiWinCelebrationCueResolver))
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiTileComponentViews.DORA_INDICATOR,
                dtoClass = RiichiDoraIndicatorViewDto::class,
                serializer = RiichiDoraIndicatorViewDto.serializer(),
                toDto = { RiichiDoraIndicatorViewDto },
                toValue = {},
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiTileComponentViews.RED_DORA,
                dtoClass = RiichiRedDoraViewDto::class,
                serializer = RiichiRedDoraViewDto.serializer(),
                toDto = { RiichiRedDoraViewDto },
                toValue = {},
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiTableComponentViews.POT_POINTS,
                dtoClass = RiichiPotPointsViewDto::class,
                serializer = RiichiPotPointsViewDto.serializer(),
                toDto = ::RiichiPotPointsViewDto,
                toValue = { it.points },
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiPlayerComponentViews.DECLARATION,
                dtoClass = RiichiDeclarationViewDto::class,
                serializer = RiichiDeclarationViewDto.serializer(),
                toDto = { it.toDto() },
                toValue = { it.toDomain() },
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiPlayerComponentViews.PERMANENT_FURITEN,
                dtoClass = RiichiPermanentFuritenViewDto::class,
                serializer = RiichiPermanentFuritenViewDto.serializer(),
                toDto = { RiichiPermanentFuritenViewDto },
                toValue = {},
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = RiichiPlayerComponentViews.PAO_LIABILITY,
                dtoClass = RiichiPaoLiabilityViewDto::class,
                serializer = RiichiPaoLiabilityViewDto.serializer(),
                toDto = { RiichiPaoLiabilityViewDto(it.toDto()) },
                toValue = { it.liability.toDomain() },
            ),
        )
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = RiichiRuleConfig::class,
                dtoClass = RiichiRuleConfigDto::class,
                serializer = RiichiRuleConfigDto.serializer(),
                toDto = { value, converter -> value.toRiichiDto(converter) },
                toDomain = { dto, converter -> dto.toDomain(converter) },
            ),
        )
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = ThreePlayerRiichiRuleConfig::class,
                dtoClass = ThreePlayerRiichiRuleConfigDto::class,
                serializer = ThreePlayerRiichiRuleConfigDto.serializer(),
                toDto = { value, converter -> value.toThreePlayerRiichiDto(converter) },
                toDomain = { dto, converter -> dto.toDomain(converter) },
            ),
        )
        registries.scoreConfig.register(
            definition = DtoDefinition(
                domainClass = RiichiScoreConfig::class,
                dtoClass = RiichiScoreConfigDto::class,
                serializer = RiichiScoreConfigDto.serializer(),
                toDto = RiichiScoreConfig::toRiichiDto,
                toDomain = RiichiScoreConfigDto::toDomain,
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = RiichiGameLength.OneGame::class,
                dtoClass = RiichiGameLengthDto.OneGame::class,
                serializer = RiichiGameLengthDto.OneGame.serializer(),
                toDto = { RiichiGameLengthDto.OneGame },
                toDomain = { RiichiGameLength.OneGame },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = RiichiGameLength.East::class,
                dtoClass = RiichiGameLengthDto.East::class,
                serializer = RiichiGameLengthDto.East.serializer(),
                toDto = { RiichiGameLengthDto.East },
                toDomain = { RiichiGameLength.East },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = RiichiGameLength.TwoWinds::class,
                dtoClass = RiichiGameLengthDto.TwoWinds::class,
                serializer = RiichiGameLengthDto.TwoWinds.serializer(),
                toDto = { RiichiGameLengthDto.TwoWinds },
                toDomain = { RiichiGameLength.TwoWinds },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.Normal::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.Normal::class,
                serializer = RiichiExhaustiveDrawReasonDto.Normal.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.Normal },
                toDomain = { RiichiExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.KyuushuKyuuhai::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.KyuushuKyuuhai::class,
                serializer = RiichiExhaustiveDrawReasonDto.KyuushuKyuuhai.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.KyuushuKyuuhai },
                toDomain = { RiichiExhaustiveDrawReason.KyuushuKyuuhai },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.SuufonRenda::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.SuufonRenda::class,
                serializer = RiichiExhaustiveDrawReasonDto.SuufonRenda.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.SuufonRenda },
                toDomain = { RiichiExhaustiveDrawReason.SuufonRenda },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.SuukanNagare::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.SuukanNagare::class,
                serializer = RiichiExhaustiveDrawReasonDto.SuukanNagare.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.SuukanNagare },
                toDomain = { RiichiExhaustiveDrawReason.SuukanNagare },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.SuuchaRiichi::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.SuuchaRiichi::class,
                serializer = RiichiExhaustiveDrawReasonDto.SuuchaRiichi.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.SuuchaRiichi },
                toDomain = { RiichiExhaustiveDrawReason.SuuchaRiichi },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.SanchaHou::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.SanchaHou::class,
                serializer = RiichiExhaustiveDrawReasonDto.SanchaHou.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.SanchaHou },
                toDomain = { RiichiExhaustiveDrawReason.SanchaHou },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = RiichiExhaustiveDrawReason.DoubleRonAbort::class,
                dtoClass = RiichiExhaustiveDrawReasonDto.DoubleRonAbort::class,
                serializer = RiichiExhaustiveDrawReasonDto.DoubleRonAbort.serializer(),
                toDto = { RiichiExhaustiveDrawReasonDto.DoubleRonAbort },
                toDomain = { RiichiExhaustiveDrawReason.DoubleRonAbort },
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = RiichiGameAction.Riichi::class,
                dtoClass = RiichiGameActionDto::class,
                serializer = RiichiGameActionDto.serializer(),
                toDto = { RiichiGameActionDto },
                toDomain = { RiichiGameAction.Riichi },
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = RiichiGameAction.PullNorth::class,
                dtoClass = RiichiPullNorthActionDto::class,
                serializer = RiichiPullNorthActionDto.serializer(),
                toDto = { RiichiPullNorthActionDto },
                toDomain = { RiichiGameAction.PullNorth },
            ),
        )
        registries.extensionGameCommand.register(
            definition = DtoDefinition(
                domainClass = RiichiGameCommand::class,
                dtoClass = RiichiGameCommandDto::class,
                serializer = RiichiGameCommandDto.serializer(),
                toDto = { RiichiGameCommandDto(it.tileId.toString()) },
                toDomain = { RiichiGameCommand(parseCanonicalUuid(it.tileId)) },
            ),
        )
        registries.extensionGameCommand.register(
            definition = DtoDefinition(
                domainClass = RiichiPullNorthCommand::class,
                dtoClass = RiichiPullNorthCommandDto::class,
                serializer = RiichiPullNorthCommandDto.serializer(),
                toDto = { RiichiPullNorthCommandDto },
                toDomain = { RiichiPullNorthCommand },
            ),
        )
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        registerRiichiPlayerComponents(registry)
        registerRiichiTableComponents(registry)
        registerRiichiTileComponents(registry)
        registerRiichiDiscardComponents(registry)
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registries.componentViews.register(
            definition = ComponentViewPersistenceDefinition(
                viewType = RiichiTileComponentViews.DORA_INDICATOR,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewPersistenceDefinition(
                viewType = RiichiTileComponentViews.RED_DORA,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiTileComponents.DORA_INDICATOR,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiTileComponents.RED_DORA,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiTableComponents.POT_POINTS,
                serializer = ComponentIntPersistenceDto.serializer(),
                toDto = ::ComponentIntPersistenceDto,
                toDomain = { it.value },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiTableComponents.WALL_PROGRESS,
                serializer = RiichiWallProgressPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiPlayerComponents.DECLARATION,
                serializer = RiichiDeclarationPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiPlayerComponents.PERMANENT_FURITEN,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiPlayerComponents.PAO_LIABILITY,
                serializer = RiichiPaoLiabilityPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = RiichiDiscardComponents.RIICHI_DECLARED,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = "mahjongcraft:riichi/rule_config",
                domainClass = RiichiRuleConfig::class,
                serializer = RiichiRuleConfigPersistenceDto.serializer(),
                toDto = RiichiRuleConfig::toPersistenceDto,
                toDomain = RiichiRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = "mahjongcraft:riichi_three_player/rule_config",
                domainClass = ThreePlayerRiichiRuleConfig::class,
                serializer = ThreePlayerRiichiRuleConfigPersistenceDto.serializer(),
                toDto = ThreePlayerRiichiRuleConfig::toPersistenceDto,
                toDomain = ThreePlayerRiichiRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registries.discardPiles.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiPersistenceKeys.DISCARD_PILE,
                domainClass = RiichiDiscardPile::class,
                serializer = RiichiDiscardPilePersistenceDto.serializer(),
                toDto = { value, converter -> value.toPersistenceDto(converter.components) },
                toDomain = { dto, converter -> dto.toDomain(converter.components) },
                compactInReplay = true,
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.Normal.id,
                domainClass = RiichiExhaustiveDrawReason.Normal::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.NORMAL) },
                toDomain = { RiichiExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
                domainClass = RiichiExhaustiveDrawReason.KyuushuKyuuhai::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.KYUUSHU_KYUUHAI) },
                toDomain = { RiichiExhaustiveDrawReason.KyuushuKyuuhai },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.SuufonRenda.id,
                domainClass = RiichiExhaustiveDrawReason.SuufonRenda::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.SUUFON_RENDA) },
                toDomain = { RiichiExhaustiveDrawReason.SuufonRenda },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.SuukanNagare.id,
                domainClass = RiichiExhaustiveDrawReason.SuukanNagare::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.SUUKAN_NAGARE) },
                toDomain = { RiichiExhaustiveDrawReason.SuukanNagare },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.SuuchaRiichi.id,
                domainClass = RiichiExhaustiveDrawReason.SuuchaRiichi::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.SUUCHA_RIICHI) },
                toDomain = { RiichiExhaustiveDrawReason.SuuchaRiichi },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.SanchaHou.id,
                domainClass = RiichiExhaustiveDrawReason.SanchaHou::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.SANCHA_HOU) },
                toDomain = { RiichiExhaustiveDrawReason.SanchaHou },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiExhaustiveDrawReason.DoubleRonAbort.id,
                domainClass = RiichiExhaustiveDrawReason.DoubleRonAbort::class,
                serializer = RiichiExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { RiichiExhaustiveDrawReasonPersistenceDto(RiichiExhaustiveDrawReasonPersistenceValue.DOUBLE_RON_ABORT) },
                toDomain = { RiichiExhaustiveDrawReason.DoubleRonAbort },
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiGameAction.Riichi.id,
                domainClass = RiichiGameAction.Riichi::class,
                serializer = RiichiGameActionPersistenceDto.serializer(),
                toDto = { RiichiGameActionPersistenceDto },
                toDomain = { RiichiGameAction.Riichi },
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = RiichiGameAction.PullNorth.id,
                domainClass = RiichiGameAction.PullNorth::class,
                serializer = RiichiPullNorthActionPersistenceDto.serializer(),
                toDto = { RiichiPullNorthActionPersistenceDto },
                toDomain = { RiichiGameAction.PullNorth },
            ),
        )
    }

    override fun registerGameActionAiHandlers(registry: ExtensionGameActionAiRegistrar) {
        registry.register(ExtensionGameActionAiDefinition(RiichiGameAction.Riichi::class, RiichiDeclarationAiHandler))
        registry.register(ExtensionGameActionAiDefinition(RiichiGameAction.PullNorth::class, RiichiPullNorthAiHandler))
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        registry.register(OpponentModelDefinition(RiichiRuleModuleIds.RIICHI) { module, depth -> RiichiOpponentModel(rules = module.createPositionRules(), readingDepth = depth) })
        registry.register(
            definition = OpponentModelDefinition(RiichiRuleModuleIds.THREE_PLAYER) { module, depth ->
                RiichiOpponentModel(rules = module.createPositionRules(), readingDepth = depth)
            },
        )
    }

    override fun registerGameActionCommandFactories(registry: ExtensionGameActionCommandFactoryRegistrar) {
        registry.register(
            definition = ExtensionGameActionCommandFactoryDefinition(RiichiGameAction.Riichi::class) { _, selectedTileIds ->
                selectedTileIds.singleOrNull()?.let(::RiichiGameCommand)
            },
        )
        registry.register(ExtensionGameActionCommandFactoryDefinition(RiichiGameAction.PullNorth::class) { _, _ -> RiichiPullNorthCommand })
    }

    /** 立直交給 [DeclareRiichiUseCase]，拔北交給執行環境的移出手牌操作。 */
    override fun registerGameCommandHandlers(registry: ExtensionGameCommandExecutorRegistrar) {
        registry.register(
            definition = ExtensionGameCommandHandlerDefinition(RiichiGameCommand::class) { context ->
                val declareRiichiUseCase = DeclareRiichiUseCase(context = context)
                object : ExtensionGameCommandHandler<RiichiGameCommand> {
                    override suspend fun execute(
                        gameId: Uuid,
                        playerId: Uuid,
                        command: RiichiGameCommand,
                    ): Outcome<Unit, GameError> = declareRiichiUseCase(gameId, playerId, command.tileId)
                }
            },
        )
        registry.register(
            definition = ExtensionGameCommandHandlerDefinition(RiichiPullNorthCommand::class) { context ->
                object : ExtensionGameCommandHandler<RiichiPullNorthCommand> {
                    override suspend fun execute(
                        gameId: Uuid,
                        playerId: Uuid,
                        command: RiichiPullNorthCommand,
                    ): Outcome<Unit, GameError> = context.declareTileSetAside(gameId, playerId, RIICHI_PULL_NORTH_GAME_ACTION)
                }
            },
        )
    }

    override fun registerPostReactionRoundOutcomeResolvers(registry: PostReactionRoundOutcomeResolverRegistrar) {
        registry.register(RiichiNagashiManganOutcomeResolver())
        registry.register(RiichiNagashiManganOutcomeResolver(RiichiRuleModuleIds.THREE_PLAYER))
    }

    /**
     * 主動觸發的途中流局。
     *
     * - 四人日麻：四風連打、四家立直、四槓散了。
     * - 三人日麻：只有四槓散了。
     */
    override fun registerPostActionExhaustiveDrawResolvers(registry: PostActionExhaustiveDrawResolverRegistrar) {
        registry.register(RiichiSuufonRendaResolver())
        registry.register(RiichiSuuchaRiichiResolver())
        registry.register(RiichiSuukanNagareResolver())
        registry.register(RiichiSuukanNagareResolver(RiichiRuleModuleIds.THREE_PLAYER))
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(WinSettlementDetailResolverDefinition(RiichiRuleModuleIds.RIICHI, RiichiWinSettlementDetailResolver))
        registry.register(WinSettlementDetailResolverDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiWinSettlementDetailResolver))
    }

    override fun registerGameEventPublicMarkerResolvers(registry: GameEventPublicMarkerResolverRegistrar) {
        registry.register(GameEventPublicMarkerResolverDefinition(RiichiRuleModuleIds.RIICHI, RiichiGameEventPublicMarkerResolver))
        registry.register(GameEventPublicMarkerResolverDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiGameEventPublicMarkerResolver))
    }

    override fun registerPlayerStatisticsItems(registry: PlayerStatisticsItemRegistrar) {
        registry.register(PlayerStatisticsItemsDefinition(RiichiRuleModuleIds.RIICHI, RiichiStatisticsItems.ALL))
        registry.register(PlayerStatisticsItemsDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiStatisticsItems.ALL))
    }
}
