package com.doublemoon1119.mahjongcraft.rules.taiwan.extension

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.ExtensionGameActionAiRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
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
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceDtoRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.persistence.component.ComponentUnitPersistenceDto
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.taiwan.ai.TaiwanOpponentModel
import com.doublemoon1119.mahjongcraft.rules.taiwan.ai.TaiwanReadyDeclarationAiHandler
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanDeclareReadyCommand
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanFourKansResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanFourWindsResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanExhaustiveDrawReasonPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanExhaustiveDrawReasonPersistenceValue
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanGameActionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanPaoLiabilityPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanPendingFlowerFollowUpPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanPersistenceKeys
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanReadyDeclarationPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.TaiwanRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanDeclareReadyCommandDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanGameActionDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanGameLengthDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanPassedWinViewDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanReadyDeclarationViewDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.TaiwanScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.toDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.format.protocol.toTaiwanDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TAIWAN_DECLARE_READY_ACTION
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanTableComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.registerTaiwanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.registerTaiwanTableComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.uuid.Uuid

/**
 * 隨 MahjongCraft 發布的台麻 extension。
 *
 * 台麻在平台無關層的所有登記都寫在這裡，透過與第三方相同的 [MahjongExtension] 回呼登記，包含：
 *
 * - 規則模組與花牌牌種。
 * - 規則設定與牌河的網路及存檔格式，以及牌譜牌河格式。
 */
object TaiwanMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("taiwan")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(MahjongModuleDefinition(TaiwanRuleConfig::class, TaiwanRuleModuleIds.TAIWAN) { config, id -> TaiwanRuleModule(id, config) })
    }

    @RemoveIn("0.5.0", "Use FlowerTiles in the rule, keep its seat winds, and read taiwan/* tiles of older saves and replays.")
    @Suppress("DEPRECATION")
    override fun registerTileTypes(registry: TileTypeRegistrar) {
        TaiwanTileTypes.ALL.forEach { id -> registry.register(TileTypeDefinition(id)) }
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        registerTaiwanTableComponents(registry)
        registerTaiwanPlayerComponents(registry)
    }

    override fun registerGameActionAiHandlers(registry: ExtensionGameActionAiRegistrar) {
        registry.register(ExtensionGameActionAiDefinition(TaiwanGameAction.DeclareReady::class, TaiwanReadyDeclarationAiHandler))
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        registry.register(
            definition = OpponentModelDefinition(TaiwanRuleModuleIds.TAIWAN) { module, depth ->
                TaiwanOpponentModel(scoreConfig = (module.config as TaiwanRuleConfig).scoreConfig, readingDepth = depth)
            },
        )
    }

    override fun registerGameActionCommandFactories(registry: ExtensionGameActionCommandFactoryRegistrar) {
        registry.register(
            definition = ExtensionGameActionCommandFactoryDefinition(TaiwanGameAction.DeclareReady::class) { _, selectedTileIds ->
                selectedTileIds.singleOrNull()?.let(::TaiwanDeclareReadyCommand)
            },
        )
    }

    /** 宣告聽牌由共用的宣告並打牌流程處理。 */
    override fun registerGameCommandHandlers(registry: ExtensionGameCommandExecutorRegistrar) {
        registry.register(
            definition = ExtensionGameCommandHandlerDefinition(TaiwanDeclareReadyCommand::class) { context ->
                object : ExtensionGameCommandHandler<TaiwanDeclareReadyCommand> {
                    override suspend fun execute(
                        gameId: Uuid,
                        playerId: Uuid,
                        command: TaiwanDeclareReadyCommand,
                    ): Outcome<Unit, GameError> = context.declareAndDiscard(
                        gameId = gameId,
                        playerId = playerId,
                        action = TAIWAN_DECLARE_READY_ACTION,
                        tileId = command.tileId,
                    )
                }
            },
        )
    }

    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(TaiwanFlowerRuleDecisionResolver)
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(WinSettlementDetailResolverDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanWinSettlementDetailResolver))
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        registry.register(WinCelebrationCueResolverDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanWinCelebrationCueResolver))
    }

    /** 登記固定的四槓流局與可選的四風連打判定。 */
    override fun registerPostActionExhaustiveDrawResolvers(registry: PostActionExhaustiveDrawResolverRegistrar) {
        registry.register(TaiwanFourKansResolver())
        registry.register(TaiwanFourWindsResolver())
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = TaiwanPlayerComponentViews.READY_DECLARATION,
                dtoClass = TaiwanReadyDeclarationViewDto::class,
                serializer = TaiwanReadyDeclarationViewDto.serializer(),
                toDto = { it.toDto() },
                toValue = { it.toDomain() },
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = TaiwanPlayerComponentViews.PASSED_WIN,
                dtoClass = TaiwanPassedWinViewDto::class,
                serializer = TaiwanPassedWinViewDto.serializer(),
                toDto = { TaiwanPassedWinViewDto },
                toValue = {},
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameAction.RevealFlower::class,
                dtoClass = TaiwanGameActionDto.RevealFlower::class,
                serializer = TaiwanGameActionDto.RevealFlower.serializer(),
                toDto = { TaiwanGameActionDto.RevealFlower },
                toDomain = { TaiwanGameAction.RevealFlower },
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameAction.DeclareReady::class,
                dtoClass = TaiwanGameActionDto.DeclareReady::class,
                serializer = TaiwanGameActionDto.DeclareReady.serializer(),
                toDto = { TaiwanGameActionDto.DeclareReady },
                toDomain = { TaiwanGameAction.DeclareReady },
            ),
        )
        registries.extensionGameCommand.register(
            definition = DtoDefinition(
                domainClass = TaiwanDeclareReadyCommand::class,
                dtoClass = TaiwanDeclareReadyCommandDto::class,
                serializer = TaiwanDeclareReadyCommandDto.serializer(),
                toDto = { TaiwanDeclareReadyCommandDto(it.tileId.toString()) },
                toDomain = { TaiwanDeclareReadyCommand(parseCanonicalUuid(it.tileId)) },
            ),
        )
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = TaiwanRuleConfig::class,
                dtoClass = TaiwanRuleConfigDto::class,
                serializer = TaiwanRuleConfigDto.serializer(),
                toDto = { value, converter -> value.toTaiwanDto(converter) },
                toDomain = { dto, converter -> dto.toDomain(converter) },
            ),
        )
        registries.scoreConfig.register(
            definition = DtoDefinition(
                domainClass = TaiwanScoreConfig::class,
                dtoClass = TaiwanScoreConfigDto::class,
                serializer = TaiwanScoreConfigDto.serializer(),
                toDto = TaiwanScoreConfig::toTaiwanDto,
                toDomain = TaiwanScoreConfigDto::toDomain,
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameLength.OneGame::class,
                dtoClass = TaiwanGameLengthDto.OneGame::class,
                serializer = TaiwanGameLengthDto.OneGame.serializer(),
                toDto = { TaiwanGameLengthDto.OneGame },
                toDomain = { TaiwanGameLength.OneGame },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = TaiwanExhaustiveDrawReason.Normal::class,
                dtoClass = TaiwanExhaustiveDrawReasonDto.Normal::class,
                serializer = TaiwanExhaustiveDrawReasonDto.Normal.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonDto.Normal },
                toDomain = { TaiwanExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = TaiwanExhaustiveDrawReason.NoSupplementalTile::class,
                dtoClass = TaiwanExhaustiveDrawReasonDto.NoSupplementalTile::class,
                serializer = TaiwanExhaustiveDrawReasonDto.NoSupplementalTile.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonDto.NoSupplementalTile },
                toDomain = { TaiwanExhaustiveDrawReason.NoSupplementalTile },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = TaiwanExhaustiveDrawReason.FourKans::class,
                dtoClass = TaiwanExhaustiveDrawReasonDto.FourKans::class,
                serializer = TaiwanExhaustiveDrawReasonDto.FourKans.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonDto.FourKans },
                toDomain = { TaiwanExhaustiveDrawReason.FourKans },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = TaiwanExhaustiveDrawReason.FourWinds::class,
                dtoClass = TaiwanExhaustiveDrawReasonDto.FourWinds::class,
                serializer = TaiwanExhaustiveDrawReasonDto.FourWinds.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonDto.FourWinds },
                toDomain = { TaiwanExhaustiveDrawReason.FourWinds },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameLength.East::class,
                dtoClass = TaiwanGameLengthDto.East::class,
                serializer = TaiwanGameLengthDto.East.serializer(),
                toDto = { TaiwanGameLengthDto.East },
                toDomain = { TaiwanGameLength.East },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameLength.TwoWinds::class,
                dtoClass = TaiwanGameLengthDto.TwoWinds::class,
                serializer = TaiwanGameLengthDto.TwoWinds.serializer(),
                toDto = { TaiwanGameLengthDto.TwoWinds },
                toDomain = { TaiwanGameLength.TwoWinds },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = TaiwanGameLength.FourWinds::class,
                dtoClass = TaiwanGameLengthDto.FourWinds::class,
                serializer = TaiwanGameLengthDto.FourWinds.serializer(),
                toDto = { TaiwanGameLengthDto.FourWinds },
                toDomain = { TaiwanGameLength.FourWinds },
            ),
        )
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = TaiwanPlayerComponents.READY_DECLARATION,
                serializer = TaiwanReadyDeclarationPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = TaiwanPlayerComponents.PAO_LIABILITY,
                serializer = TaiwanPaoLiabilityPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = TaiwanPlayerComponents.PASSED_WIN,
                serializer = ComponentUnitPersistenceDto.serializer(),
                toDto = { ComponentUnitPersistenceDto },
                toDomain = {},
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanGameAction.RevealFlower.id,
                domainClass = TaiwanGameAction.RevealFlower::class,
                serializer = TaiwanGameActionPersistenceDto.RevealFlower.serializer(),
                toDto = { TaiwanGameActionPersistenceDto.RevealFlower },
                toDomain = { TaiwanGameAction.RevealFlower },
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanGameAction.DeclareReady.id,
                domainClass = TaiwanGameAction.DeclareReady::class,
                serializer = TaiwanGameActionPersistenceDto.DeclareReady.serializer(),
                toDto = { TaiwanGameActionPersistenceDto.DeclareReady },
                toDomain = { TaiwanGameAction.DeclareReady },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = TaiwanTableComponents.PENDING_FLOWER_FOLLOW_UP,
                serializer = TaiwanPendingFlowerFollowUpPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = "mahjongcraft:taiwan/rule_config",
                domainClass = TaiwanRuleConfig::class,
                serializer = TaiwanRuleConfigPersistenceDto.serializer(),
                toDto = TaiwanRuleConfig::toPersistenceDto,
                toDomain = TaiwanRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registerDiscardPile(registries.discardPiles)
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanExhaustiveDrawReason.Normal.id,
                domainClass = TaiwanExhaustiveDrawReason.Normal::class,
                serializer = TaiwanExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonPersistenceDto(TaiwanExhaustiveDrawReasonPersistenceValue.NORMAL) },
                toDomain = { TaiwanExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanExhaustiveDrawReason.NoSupplementalTile.id,
                domainClass = TaiwanExhaustiveDrawReason.NoSupplementalTile::class,
                serializer = TaiwanExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonPersistenceDto(TaiwanExhaustiveDrawReasonPersistenceValue.NO_SUPPLEMENTAL_TILE) },
                toDomain = { TaiwanExhaustiveDrawReason.NoSupplementalTile },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanExhaustiveDrawReason.FourKans.id,
                domainClass = TaiwanExhaustiveDrawReason.FourKans::class,
                serializer = TaiwanExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonPersistenceDto(TaiwanExhaustiveDrawReasonPersistenceValue.FOUR_KANS) },
                toDomain = { TaiwanExhaustiveDrawReason.FourKans },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanExhaustiveDrawReason.FourWinds.id,
                domainClass = TaiwanExhaustiveDrawReason.FourWinds::class,
                serializer = TaiwanExhaustiveDrawReasonPersistenceDto.serializer(),
                toDto = { TaiwanExhaustiveDrawReasonPersistenceDto(TaiwanExhaustiveDrawReasonPersistenceValue.FOUR_WINDS) },
                toDomain = { TaiwanExhaustiveDrawReason.FourWinds },
            ),
        )
    }

    /**
     * 登記台灣麻將牌河的存檔轉換。
     *
     * @param registry 要登記的牌河 registry。
     */
    @RemoveIn("0.5.0", "Use PlainDiscardPile in the rule and read the discard piles of older saves and replays.")
    @Suppress("DEPRECATION")
    private fun registerDiscardPile(registry: PersistenceDtoRegistrar<DiscardPile<*>>) {
        registry.register(
            definition = PersistenceDtoDefinition(
                typeKey = TaiwanPersistenceKeys.DISCARD_PILE,
                domainClass = TaiwanDiscardPile::class,
                serializer = TaiwanDiscardPilePersistenceDto.serializer(),
                toDto = { value, converter -> value.toPersistenceDto(converter.components) },
                toDomain = { dto, converter -> dto.toDomain(converter.components) },
                compactInReplay = true,
            ),
        )
    }

    override fun registerPlayerStatisticsItems(registry: PlayerStatisticsItemRegistrar) {
        registry.register(PlayerStatisticsItemsDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanStatisticsItems.ALL))
    }
}
