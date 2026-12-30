package com.doublemoon1119.mahjongcraft.rules.sichuan.extension

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.RuleDecisionAiRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWinPatterns
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.PlayerStatisticsItemRegistrar
import com.doublemoon1119.mahjongcraft.flow.api.registration.v0.WinCelebrationCueResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinRoundContinuationResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceDtoRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.component.ComponentViewNetworkDefinition
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.ai.SichuanOpponentModel
import com.doublemoon1119.mahjongcraft.rules.sichuan.ai.SichuanRuleDecisionAi
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanWinContinuationResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanDiscardPilePersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanKanPaymentsPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanNextDealerPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanNormalExhaustiveDrawPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanPassedWinFanPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanPersistenceKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanRuleConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.SichuanVoidSuitPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toDomain
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence.toSichuanVoidSuitDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanGameLengthDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanPassedWinFanViewDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.SichuanVoidSuitViewDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.toDomain
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.toSichuanDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol.toSichuanSuitDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.registerSichuanComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/**
 * 隨 MahjongCraft 發布的四川麻將 extension。
 *
 * 四川麻將在平台無關層的所有登記都寫在這裡，透過與第三方相同的 [MahjongExtension] 回呼登記，包含：
 *
 * - 規則模組與規則資料。
 * - AI 的對手模型，以及換三張與定缺的選擇。
 * - 規則設定、牌河、規則資料、公開的定缺與流局原因的網路及存檔格式。
 */
object SichuanMahjongExtension : MahjongExtension {
    override val id: String = MahjongCraftMetadata.id("sichuan")

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(MahjongModuleDefinition(SichuanRuleConfig::class, SichuanRuleModuleIds.SICHUAN) { config, id -> SichuanRuleModule(id, config) })
    }

    override fun registerComponents(registry: ComponentRegistrar) {
        registerSichuanComponents(registry)
    }

    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(SichuanRuleDecisionResolver)
    }

    /** 以封頂後的番數比較和牌的大小。「根」依張數加番，不是番種，不累計次數。 */
    override fun registerPlayerStatisticsItems(registry: PlayerStatisticsItemRegistrar) {
        registry.register(
            definition = PlayerStatisticsItemsDefinition(
                ruleModuleId = SichuanRuleModuleIds.SICHUAN,
                winPatterns = StatisticsWinPatterns(
                    detailFieldId = SichuanWinSettlementIds.FAN_FIELD,
                    excludedEntryIds = setOf(SichuanWinSettlementIds.fan(SichuanFanType.ROOT)),
                ),
                winSize = { win -> win.quantity(SichuanWinSettlementIds.FAN_TOTAL_FIELD, SichuanWinSettlementIds.FAN_UNIT) ?: win.points },
            ),
        )
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(WinSettlementDetailResolverDefinition(SichuanRuleModuleIds.SICHUAN, SichuanWinSettlementDetailResolver))
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        registry.register(WinCelebrationCueResolverDefinition(SichuanRuleModuleIds.SICHUAN, SichuanWinCelebrationCueResolver))
    }

    override fun registerWinRoundContinuationResolvers(registry: WinRoundContinuationResolverRegistrar) {
        registry.register(SichuanWinContinuationResolver)
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        registry.register(
            definition = OpponentModelDefinition(SichuanRuleModuleIds.SICHUAN) { module, depth ->
                SichuanOpponentModel(scoreConfig = (module.config as SichuanRuleConfig).scoreConfig, readingDepth = depth)
            },
        )
    }

    override fun registerRuleDecisionAiHandlers(registry: RuleDecisionAiRegistrar) {
        registry.register(RuleDecisionAiDefinition(SichuanRuleModuleIds.SICHUAN, SichuanRuleDecisionAi))
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = SichuanPlayerComponentViews.VOID_SUIT,
                dtoClass = SichuanVoidSuitViewDto::class,
                serializer = SichuanVoidSuitViewDto.serializer(),
                toDto = { SichuanVoidSuitViewDto(it.toSichuanSuitDto()) },
                toValue = { it.suit.toDomain() },
            ),
        )
        registries.componentViews.register(
            definition = ComponentViewNetworkDefinition(
                viewType = SichuanPlayerComponentViews.PASSED_WIN_FAN,
                dtoClass = SichuanPassedWinFanViewDto::class,
                serializer = SichuanPassedWinFanViewDto.serializer(),
                toDto = { SichuanPassedWinFanViewDto(it) },
                toValue = { it.fan },
            ),
        )
        registries.ruleConfig.register(
            definition = DtoDefinition(
                domainClass = SichuanRuleConfig::class,
                dtoClass = SichuanRuleConfigDto::class,
                serializer = SichuanRuleConfigDto.serializer(),
                toDto = { value, _ -> value.toSichuanDto() },
                toDomain = { dto, _ -> dto.toDomain() },
            ),
        )
        registries.scoreConfig.register(
            definition = DtoDefinition(
                domainClass = SichuanScoreConfig::class,
                dtoClass = SichuanScoreConfigDto::class,
                serializer = SichuanScoreConfigDto.serializer(),
                toDto = { it.toSichuanDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.exhaustiveDrawReason.register(
            definition = DtoDefinition(
                domainClass = SichuanExhaustiveDrawReason.Normal::class,
                dtoClass = SichuanExhaustiveDrawReasonDto.Normal::class,
                serializer = SichuanExhaustiveDrawReasonDto.Normal.serializer(),
                toDto = { SichuanExhaustiveDrawReasonDto.Normal },
                toDomain = { SichuanExhaustiveDrawReason.Normal },
            ),
        )
        registries.gameLength.register(
            definition = DtoDefinition(
                domainClass = SichuanGameLength::class,
                dtoClass = SichuanGameLengthDto::class,
                serializer = SichuanGameLengthDto.serializer(),
                toDto = { it.toSichuanDto() },
                toDomain = { it.toDomain() },
            ),
        )
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registries.ruleConfigs.register(
            definition = PersistenceDtoDefinition(
                typeKey = SichuanPersistenceKeys.RULE_CONFIG,
                domainClass = SichuanRuleConfig::class,
                serializer = SichuanRuleConfigPersistenceDto.serializer(),
                toDto = SichuanRuleConfig::toPersistenceDto,
                toDomain = SichuanRuleConfigPersistenceDto::toDomain,
                compactInReplay = true,
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = SichuanPlayerComponents.VOID_SUIT,
                serializer = SichuanVoidSuitPersistenceDto.serializer(),
                toDto = { it.toSichuanVoidSuitDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = SichuanPlayerComponents.PASSED_WIN_FAN,
                serializer = SichuanPassedWinFanPersistenceDto.serializer(),
                toDto = { SichuanPassedWinFanPersistenceDto(it) },
                toDomain = { it.fan },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = SichuanTableComponents.KAN_PAYMENTS,
                serializer = SichuanKanPaymentsPersistenceDto.serializer(),
                toDto = { it.toPersistenceDto() },
                toDomain = { it.toDomain() },
            ),
        )
        registries.components.register(
            definition = ComponentPersistenceDefinition(
                component = SichuanTableComponents.NEXT_DEALER,
                serializer = SichuanNextDealerPersistenceDto.serializer(),
                toDto = { SichuanNextDealerPersistenceDto(it.toString()) },
                toDomain = { parseCanonicalUuid(it.playerId) },
            ),
        )
        registerDiscardPile(registries.discardPiles)
        registries.exhaustiveDrawReasons.register(
            definition = PersistenceDtoDefinition(
                typeKey = SichuanExhaustiveDrawReason.Normal.id,
                domainClass = SichuanExhaustiveDrawReason.Normal::class,
                serializer = SichuanNormalExhaustiveDrawPersistenceDto.serializer(),
                toDto = { SichuanNormalExhaustiveDrawPersistenceDto },
                toDomain = { SichuanExhaustiveDrawReason.Normal },
            ),
        )
    }

    /**
     * 登記四川麻將牌河的存檔轉換。
     *
     * @param registry 要登記的牌河 registry。
     */
    @RemoveIn("0.5.0", "Use PlainDiscardPile in the rule and read the discard piles of older saves and replays.")
    @Suppress("DEPRECATION")
    private fun registerDiscardPile(registry: PersistenceDtoRegistrar<DiscardPile<*>>) {
        registry.register(
            definition = PersistenceDtoDefinition(
                typeKey = SichuanPersistenceKeys.DISCARD_PILE,
                domainClass = SichuanDiscardPile::class,
                serializer = SichuanDiscardPilePersistenceDto.serializer(),
                toDto = { value, converter -> value.toPersistenceDto(converter.components) },
                toDomain = { dto, converter -> dto.toDomain(converter.components) },
                compactInReplay = true,
            ),
        )
    }
}
