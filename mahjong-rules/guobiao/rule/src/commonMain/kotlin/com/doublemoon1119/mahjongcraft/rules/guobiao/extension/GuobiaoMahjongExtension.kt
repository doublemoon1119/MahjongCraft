package com.doublemoon1119.mahjongcraft.rules.guobiao.extension

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.ExtensionGameActionAiRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.RuleDecisionAiRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.WinCelebrationCueResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameActionCommandFactoryDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandler
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandlerDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameActionCommandFactoryRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameCommandExecutorRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.guobiao.ai.GuobiaoOpponentModel
import com.doublemoon1119.mahjongcraft.rules.guobiao.ai.GuobiaoRevealFlowerAiHandler
import com.doublemoon1119.mahjongcraft.rules.guobiao.ai.GuobiaoRuleDecisionAi
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoRevealFlowerCommand
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server.GuobiaoFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server.GuobiaoWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoExhaustiveDrawReasonPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoGameActionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoOpeningFlowerProgressPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoPendingFlowerReplacementPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoPersistenceKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.GuobiaoRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoGameActionDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoGameLengthDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoRevealFlowerCommandDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.GuobiaoScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol.toGuobiaoDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoDiscardPile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.registerGuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoScoreConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.uuid.Uuid

/**
 * 國標麻將 extension。
 *
 * 國標麻將在平台無關層的所有登記都寫在這裡，透過與第三方相同的 [MahjongExtension] 回呼登記，包含：
 *
 * - 規則模組、花牌牌種與規則資料。
 * - 補花流程與動作、和牌結算詳情、大牌展示理由與 AI 對手模型。
 * - 規則設定、牌河、補花與荒莊原因的網路及存檔格式。
 */
object GuobiaoMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("guobiao")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(MahjongModuleDefinition(GuobiaoRuleConfig::class, GuobiaoRuleModuleIds.GUOBIAO) { config, id -> GuobiaoRuleModule(id, config) })
    }

    override fun registerTileTypes(registry: TileTypeRegistrar) {
        GuobiaoTileTypes.ALL.forEach { id -> registry.register(TileTypeDefinition(id)) }
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        registerGuobiaoTableComponents(registry)
    }

    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(GuobiaoFlowerRuleDecisionResolver)
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        registry.register(
            definition = OpponentModelDefinition(GuobiaoRuleModuleIds.GUOBIAO) { module, depth ->
                GuobiaoOpponentModel(config = module.config as GuobiaoRuleConfig, readingDepth = depth)
            },
        )
    }

    override fun registerGameActionAiHandlers(registry: ExtensionGameActionAiRegistrar) {
        registry.register(ExtensionGameActionAiDefinition(GuobiaoGameAction.RevealFlower::class, GuobiaoRevealFlowerAiHandler))
    }

    override fun registerRuleDecisionAiHandlers(registry: RuleDecisionAiRegistrar) {
        registry.register(RuleDecisionAiDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRuleDecisionAi))
    }

    override fun registerGameActionCommandFactories(registry: ExtensionGameActionCommandFactoryRegistrar) {
        registry.register(ExtensionGameActionCommandFactoryDefinition(GuobiaoGameAction.RevealFlower::class) { _, _ -> GuobiaoRevealFlowerCommand })
    }

    /** 玩家自己選擇的補花交給執行環境的移出手牌操作。 */
    override fun registerGameCommandHandlers(registry: ExtensionGameCommandExecutorRegistrar) {
        registry.register(
            definition = ExtensionGameCommandHandlerDefinition(GuobiaoRevealFlowerCommand::class) { context ->
                object : ExtensionGameCommandHandler<GuobiaoRevealFlowerCommand> {
                    override suspend fun execute(
                        gameId: Uuid,
                        playerId: Uuid,
                        command: GuobiaoRevealFlowerCommand,
                    ): Outcome<Unit, GameError> = context.declareTileSetAside(gameId, playerId, GUOBIAO_REVEAL_FLOWER_ACTION)
                }
            },
        )
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(WinSettlementDetailResolverDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoWinSettlementDetailResolver))
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        registry.register(WinCelebrationCueResolverDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoWinCelebrationCueResolver))
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = GuobiaoRuleConfig::class,
                dtoClass = GuobiaoRuleConfigDto::class,
                serializer = GuobiaoRuleConfigDto.serializer(),
                toDto = { value, _ -> value.toGuobiaoDto() },
                toDomain = { dto, _ -> dto.toDomain() },
            ),
        )
        registries.scoreConfig.register(
            definition = DtoDefinition(
                domainClass = GuobiaoScoreConfig::class,
                dtoClass = GuobiaoScoreConfigDto::class,
                serializer = GuobiaoScoreConfigDto.serializer(),
                toDto = { GuobiaoScoreConfigDto },
                toDomain = { GuobiaoScoreConfig },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = GuobiaoGameLength::class,
                dtoClass = GuobiaoGameLengthDto::class,
                serializer = GuobiaoGameLengthDto.serializer(),
                toDto = { it.toGuobiaoDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.extensionGameAction.register(
            definition = DtoDefinition(
                domainClass = GuobiaoGameAction.RevealFlower::class,
                dtoClass = GuobiaoGameActionDto.RevealFlower::class,
                serializer = GuobiaoGameActionDto.RevealFlower.serializer(),
                toDto = { GuobiaoGameActionDto.RevealFlower },
                toDomain = { GuobiaoGameAction.RevealFlower },
            ),
        )
        registries.extensionGameCommand.register(
            definition = DtoDefinition(
                domainClass = GuobiaoRevealFlowerCommand::class,
                dtoClass = GuobiaoRevealFlowerCommandDto::class,
                serializer = GuobiaoRevealFlowerCommandDto.serializer(),
                toDto = { GuobiaoRevealFlowerCommandDto },
                toDomain = { GuobiaoRevealFlowerCommand },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = GuobiaoExhaustiveDrawReason.Normal::class,
                dtoClass = GuobiaoExhaustiveDrawReasonDto.Normal::class,
                serializer = GuobiaoExhaustiveDrawReasonDto.Normal.serializer(),
                toDto = { GuobiaoExhaustiveDrawReasonDto.Normal },
                toDomain = { GuobiaoExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = GuobiaoExhaustiveDrawReason.NoReplacementTile::class,
                dtoClass = GuobiaoExhaustiveDrawReasonDto.NoReplacementTile::class,
                serializer = GuobiaoExhaustiveDrawReasonDto.NoReplacementTile.serializer(),
                toDto = { GuobiaoExhaustiveDrawReasonDto.NoReplacementTile },
                toDomain = { GuobiaoExhaustiveDrawReason.NoReplacementTile },
            ),
        )
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = GuobiaoPersistenceKeys.RULE_CONFIG,
                domainClass = GuobiaoRuleConfig::class,
                serializer = GuobiaoRuleConfigPersistenceDto.serializer(),
                toDto = GuobiaoRuleConfig::toPersistenceDto,
                toDomain = GuobiaoRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registries.discardPiles.register(
            definition = PersistenceDtoDefinition(
                typeKey = GuobiaoPersistenceKeys.DISCARD_PILE,
                domainClass = GuobiaoDiscardPile::class,
                serializer = GuobiaoDiscardPilePersistenceDto.serializer(),
                toDto = { value, converter -> value.toPersistenceDto(converter.components) },
                toDomain = { dto, converter -> dto.toDomain(converter.components) },
                compactInReplay = true,
            ),
        )
        registries.extensionGameActions.register(
            definition = PersistenceDtoDefinition(
                typeKey = GuobiaoGameAction.RevealFlower.id,
                domainClass = GuobiaoGameAction.RevealFlower::class,
                serializer = GuobiaoGameActionPersistenceDto.RevealFlower.serializer(),
                toDto = { GuobiaoGameActionPersistenceDto.RevealFlower },
                toDomain = { GuobiaoGameAction.RevealFlower },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT,
                serializer = GuobiaoPendingFlowerReplacementPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = GuobiaoTableComponents.OPENING_FLOWER_PROGRESS,
                serializer = GuobiaoOpeningFlowerProgressPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = GuobiaoExhaustiveDrawReason.Normal.id,
                domainClass = GuobiaoExhaustiveDrawReason.Normal::class,
                serializer = GuobiaoExhaustiveDrawReasonPersistenceDto.Normal.serializer(),
                toDto = { GuobiaoExhaustiveDrawReasonPersistenceDto.Normal },
                toDomain = { GuobiaoExhaustiveDrawReason.Normal },
            ),
        )
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = GuobiaoExhaustiveDrawReason.NoReplacementTile.id,
                domainClass = GuobiaoExhaustiveDrawReason.NoReplacementTile::class,
                serializer = GuobiaoExhaustiveDrawReasonPersistenceDto.NoReplacementTile.serializer(),
                toDto = { GuobiaoExhaustiveDrawReasonPersistenceDto.NoReplacementTile },
                toDomain = { GuobiaoExhaustiveDrawReason.NoReplacementTile },
            ),
        )
    }
}
