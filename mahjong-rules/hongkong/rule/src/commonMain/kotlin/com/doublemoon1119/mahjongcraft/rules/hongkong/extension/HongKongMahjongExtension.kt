package com.doublemoon1119.mahjongcraft.rules.hongkong.extension

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.RuleDecisionAiRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.WinCelebrationCueResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.hongkong.ai.HongKongOpponentModel
import com.doublemoon1119.mahjongcraft.rules.hongkong.ai.HongKongRuleDecisionAi
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server.HongKongFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server.HongKongWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongExhaustiveDrawReasonPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongGameActionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongLiabilityPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedClaimsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedOpeningFlowerWinPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPassedWinsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPendingFlowerPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongPersistenceKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.HongKongRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongGameActionDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongGameLengthDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongPassedWinsViewDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.HongKongScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol.toHongKongDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HongKongGameAction
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongDiscardPile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedOpeningFlowerWin
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongTableComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.registerHongKongComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/**
 * 香港麻將 extension。
 *
 * 香港麻將在平台無關層的所有登記都寫在這裡，透過與第三方相同的 [MahjongExtension] 回呼登記，包含：
 *
 * - 規則模組、花牌牌種與規則資料。
 * - 補花流程與動作、食糊結算詳情、例牌展示理由，以及 AI 的對手模型與規則選擇。
 * - 規則設定、牌河、補花、過水、包牌與流局原因的網路及存檔格式。
 */
object HongKongMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("hongkong")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(MahjongModuleDefinition(HongKongRuleConfig::class, HongKongRuleModuleIds.HONG_KONG) { config, id -> HongKongRuleModule(id, config) })
    }

    override fun registerTileTypes(registry: TileTypeRegistrar) {
        HongKongTileTypes.ALL.forEach { id -> registry.register(TileTypeDefinition(id)) }
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        registerHongKongComponents(registry)
    }

    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(HongKongFlowerRuleDecisionResolver)
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        registry.register(
            definition = OpponentModelDefinition(HongKongRuleModuleIds.HONG_KONG) { module, depth ->
                HongKongOpponentModel(config = module.config as HongKongRuleConfig, readingDepth = depth)
            },
        )
    }

    override fun registerRuleDecisionAiHandlers(registry: RuleDecisionAiRegistrar) {
        registry.register(RuleDecisionAiDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongRuleDecisionAi))
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(WinSettlementDetailResolverDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongWinSettlementDetailResolver))
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        registry.register(WinCelebrationCueResolverDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongWinCelebrationCueResolver))
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = HongKongRuleConfig::class,
                dtoClass = HongKongRuleConfigDto::class,
                serializer = HongKongRuleConfigDto.serializer(),
                toDto = { value, _ -> value.toHongKongDto() },
                toDomain = { dto, _ -> dto.toDomain() },
            ),
        )
        registries.scoreConfig.register(
            definition = DtoDefinition(
                domainClass = HongKongScoreConfig::class,
                dtoClass = HongKongScoreConfigDto::class,
                serializer = HongKongScoreConfigDto.serializer(),
                toDto = { HongKongScoreConfigDto },
                toDomain = { HongKongScoreConfig },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = HongKongGameLength::class,
                dtoClass = HongKongGameLengthDto::class,
                serializer = HongKongGameLengthDto.serializer(),
                toDto = { it.toHongKongDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = HongKongGameAction.RevealFlower::class,
                dtoClass = HongKongGameActionDto.RevealFlower::class,
                serializer = HongKongGameActionDto.RevealFlower.serializer(),
                toDto = { HongKongGameActionDto.RevealFlower },
                toDomain = { HongKongGameAction.RevealFlower },
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = HongKongPlayerComponentViews.PASSED_WINS,
                dtoClass = HongKongPassedWinsViewDto::class,
                serializer = HongKongPassedWinsViewDto.serializer(),
                toDto = { it.toHongKongDto() },
                toValue = { it.toDomain() },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = HongKongExhaustiveDrawReason.Normal::class,
                dtoClass = HongKongExhaustiveDrawReasonDto.Normal::class,
                serializer = HongKongExhaustiveDrawReasonDto.Normal.serializer(),
                toDto = { HongKongExhaustiveDrawReasonDto.Normal },
                toDomain = { HongKongExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = HongKongExhaustiveDrawReason.NoReplacementTile::class,
                dtoClass = HongKongExhaustiveDrawReasonDto.NoReplacementTile::class,
                serializer = HongKongExhaustiveDrawReasonDto.NoReplacementTile.serializer(),
                toDto = { HongKongExhaustiveDrawReasonDto.NoReplacementTile },
                toDomain = { HongKongExhaustiveDrawReason.NoReplacementTile },
            ),
        )
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = HongKongPersistenceKeys.RULE_CONFIG,
                domainClass = HongKongRuleConfig::class,
                serializer = HongKongRuleConfigPersistenceDto.serializer(),
                toDto = HongKongRuleConfig::toPersistenceDto,
                toDomain = HongKongRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registries.discardPiles.register(
            definition = PersistenceDtoDefinition(
                typeKey = HongKongPersistenceKeys.DISCARD_PILE,
                domainClass = HongKongDiscardPile::class,
                serializer = HongKongDiscardPilePersistenceDto.serializer(),
                toDto = { value, converter -> value.toPersistenceDto(converter.components) },
                toDomain = { dto, converter -> dto.toDomain(converter.components) },
                compactInReplay = true,
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = HongKongGameAction.RevealFlower.id,
                domainClass = HongKongGameAction.RevealFlower::class,
                serializer = HongKongGameActionPersistenceDto.RevealFlower.serializer(),
                toDto = { HongKongGameActionPersistenceDto.RevealFlower },
                toDomain = { HongKongGameAction.RevealFlower },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = HongKongTableComponents.PENDING_FLOWER,
                serializer = HongKongPendingFlowerPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = HongKongPlayerComponents.PASSED_WINS,
                serializer = HongKongPassedWinsPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = HongKongPlayerComponents.PASSED_CLAIMS,
                serializer = HongKongPassedClaimsPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = HongKongPlayerComponents.PASSED_OPENING_FLOWER_WIN,
                serializer = HongKongPassedOpeningFlowerWinPersistenceDto.serializer(),
                toDto = { HongKongPassedOpeningFlowerWinPersistenceDto },
                toDomain = { HongKongPassedOpeningFlowerWin },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = HongKongPlayerComponents.LIABILITY,
                serializer = HongKongLiabilityPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = HongKongExhaustiveDrawReason.Normal.id,
                domainClass = HongKongExhaustiveDrawReason.Normal::class,
                serializer = HongKongExhaustiveDrawReasonPersistenceDto.Normal.serializer(),
                toDto = { HongKongExhaustiveDrawReasonPersistenceDto.Normal },
                toDomain = { HongKongExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = HongKongExhaustiveDrawReason.NoReplacementTile.id,
                domainClass = HongKongExhaustiveDrawReason.NoReplacementTile::class,
                serializer = HongKongExhaustiveDrawReasonPersistenceDto.NoReplacementTile.serializer(),
                toDto = { HongKongExhaustiveDrawReasonPersistenceDto.NoReplacementTile },
                toDomain = { HongKongExhaustiveDrawReason.NoReplacementTile },
            ),
        )
    }
}
