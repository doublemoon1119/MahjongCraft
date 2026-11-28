package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.ai.api.extension.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.ai.api.registration.OpponentModelRegistrar
import com.doublemoon1119.mahjongcraft.ai.riichi.RiichiOpponentModel
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.api.extension.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.api.registration.GameEventPublicMarkerResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.api.registration.WinCelebrationCueResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.common.game.event.GameEventPublicMarkerResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.game.riichi.RiichiWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.flow.network.dto.api.registration.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.flow.persistence.format.api.registration.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.PostActionExhaustiveDrawResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.PostReactionRoundOutcomeResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.WinRoundContinuationResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.game.riichi.RiichiGameEventPublicMarkerResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.riichi.RiichiNagashiManganOutcomeResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.riichi.RiichiSuukanNagareResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.riichi.RiichiWinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.logic.api.registration.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.GameActionVocabularyDefaultDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.AiCharacterRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.TablePropDescriberRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.AiCharacterCapabilityDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.RoomParticipantDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.AiCharacterCapabilityRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.RoomParticipantRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character.DebugSeatedParticipantAdapter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.rule.DebugAutoNorthRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.riichi.RiichiFamilyMinecraftPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugDecisionActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugNotenDeclarationRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugAutoNorthRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugNotenDeclarationRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugNotenDeclarationRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugWinnerDealerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugWinnerDealerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugAutoNorthRiichiNetworkDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugAutoNorthRiichiPersistenceDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugNotenDeclarationRiichiNetworkDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugNotenDeclarationRiichiPersistenceDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugWinnerDealerRiichiNetworkDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.registerDebugWinnerDealerRiichiPersistenceDtos
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import org.koin.core.context.GlobalContext

/**
 * 只在開發環境登記的 debug 整合，讓 debug 指令與情境需要的流程能在遊戲內驗證。
 *
 * 登記內容：
 *
 * - 內建規則沒有自己的規則選擇流程時，補上 debug 用的規則選擇。
 * - 可切換的胡牌後本局繼續流程、debug 情境對手使用的腳本 AI，以及決策文字卡的預覽用語。
 * - 開發用的 [DebugAutoNorthRiichiRuleModule]、[DebugWinnerDealerRiichiRuleModule] 與 [DebugNotenDeclarationRiichiRuleModule]。
 *   它們分別沿用三人與四人日麻的途中流局、結算與 Minecraft 呈現，沒有房間設定畫面，只能透過 debug 情境載入。
 * - [DebugNotenDeclarationRiichiRuleModule] 另外使用自己的規則選擇流程 [DebugNotenDeclarationRuleDecisionResolver]。
 *
 * 只有開發執行會載入 debug 模組，正式環境沒有這個 extension。由 debug 模組的擴充進入點建立，
 * 此時本體已載入 debug 服務，狀態從全域的 Koin 取得。
 *
 * @property winRoundContinuationState debug 指令切換胡牌後本局繼續流程時共用的狀態。
 */
internal class DebugMahjongExtension(
    private val winRoundContinuationState: DebugWinRoundContinuationState = GlobalContext.get().get(),
) : MahjongExtension,
    MinecraftMahjongExtension,
    NativeMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("debug")

    override fun registerAiCharacters(registry: AiCharacterRegistrar) {
        registry.register(DebugSeatedParticipantAdapter.CHARACTER)
    }

    override fun registerAiCharacterCapabilities(registry: AiCharacterCapabilityRegistrar) {
        registry.register(AiCharacterCapabilityDefinition(DebugSeatedParticipantAdapter.ID, DebugSeatedParticipantAdapter.WORLD))
    }

    override fun registerRoomParticipants(registry: RoomParticipantRegistrar) {
        registry.register(RoomParticipantDefinition(DebugSeatedParticipantAdapter.ID, DebugSeatedParticipantAdapter.PARTICIPANT))
    }

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(
            definition = MahjongModuleDefinition(DebugAutoNorthRiichiRuleConfig::class, DebugAutoNorthRiichiRuleModule.ID) { config, id ->
                DebugAutoNorthRiichiRuleModule(id, config)
            },
        )
        registry.register(
            definition = MahjongModuleDefinition(DebugWinnerDealerRiichiRuleConfig::class, DebugWinnerDealerRiichiRuleModule.ID) { config, id ->
                DebugWinnerDealerRiichiRuleModule(id, config)
            },
        )
        registry.register(
            definition = MahjongModuleDefinition(DebugNotenDeclarationRiichiRuleConfig::class, DebugNotenDeclarationRiichiRuleModule.ID) { config, id ->
                DebugNotenDeclarationRiichiRuleModule(id, config)
            },
        )
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) {
        registerDebugAutoNorthRiichiNetworkDtos(registries)
        registerDebugWinnerDealerRiichiNetworkDtos(registries)
        registerDebugNotenDeclarationRiichiNetworkDtos(registries)
    }

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) {
        registerDebugAutoNorthRiichiPersistenceDtos(registries)
        registerDebugWinnerDealerRiichiPersistenceDtos(registries)
        registerDebugNotenDeclarationRiichiPersistenceDtos(registries)
    }

    override fun registerWinCelebrationCueResolvers(registry: WinCelebrationCueResolverRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(WinCelebrationCueResolverDefinition(ruleModuleId, RiichiWinCelebrationCueResolver))
        }
    }

    override fun registerOpponentModels(registry: OpponentModelRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(
                definition = OpponentModelDefinition(ruleModuleId) { module, depth ->
                    RiichiOpponentModel(rules = module.createPositionRules(), readingDepth = depth)
                },
            )
        }
    }

    override fun registerPostReactionRoundOutcomeResolvers(registry: PostReactionRoundOutcomeResolverRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> registry.register(RiichiNagashiManganOutcomeResolver(ruleModuleId)) }
    }

    override fun registerPostActionExhaustiveDrawResolvers(registry: PostActionExhaustiveDrawResolverRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> registry.register(RiichiSuukanNagareResolver(ruleModuleId)) }
    }

    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(WinSettlementDetailResolverDefinition(ruleModuleId, RiichiWinSettlementDetailResolver))
        }
    }

    override fun registerGameEventPublicMarkerResolvers(registry: GameEventPublicMarkerResolverRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(GameEventPublicMarkerResolverDefinition(ruleModuleId, RiichiGameEventPublicMarkerResolver))
        }
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(DebugAutoNorthRiichiRuleModule.ID, DebugMessageKeys.RULE_MODULE_AUTO_NORTH_RIICHI))
        registry.register(RuleModuleDisplayNameDefinition(DebugWinnerDealerRiichiRuleModule.ID, DebugMessageKeys.RULE_MODULE_WINNER_DEALER_RIICHI))
        registry.register(
            definition = RuleModuleDisplayNameDefinition(
                ruleModuleId = DebugNotenDeclarationRiichiRuleModule.ID,
                translationKey = DebugMessageKeys.RULE_MODULE_NOTEN_DECLARATION_RIICHI,
            ),
        )
    }

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerTileAppearance(registry, ruleModuleId) }
        DebugPublicFaceTiles.register(registry)
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerWinSettlementTemplate(registry, ruleModuleId) }
    }

    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerGameActionSounds(registry, ruleModuleId) }
    }

    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerRoundInfo(registry, ruleModuleId) }
    }

    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerDecisionStatusDisplayNames(registry, ruleModuleId) }
    }

    override fun registerTablePropDescribers(registry: TablePropDescriberRegistrar) {
        DEBUG_VARIANT_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerTableProps(registry, ruleModuleId) }
    }

    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefaultDefinition(
                actionId = DebugDecisionActionIds.TEXT_CARD,
                vocabulary = GameActionVocabulary(
                    labelKey = DebugMessageKeys.DECISION_TEXT_CARD_LABEL,
                    descriptionKey = DebugMessageKeys.DECISION_TEXT_CARD_DESCRIPTION,
                    cardBodyKey = DebugMessageKeys.DECISION_TEXT_CARD_BODY,
                    cardHintKey = DebugMessageKeys.DECISION_TEXT_CARD_HINT,
                ),
            ),
        )
        RiichiFamilyMinecraftPresentation.registerGameActionVocabulary(registry, DebugAutoNorthRiichiRuleModule.ID, includesPullNorth = true)
        RiichiFamilyMinecraftPresentation.registerGameActionVocabulary(registry, DebugWinnerDealerRiichiRuleModule.ID, includesPullNorth = false)
        RiichiFamilyMinecraftPresentation.registerGameActionVocabulary(registry, DebugNotenDeclarationRiichiRuleModule.ID, includesPullNorth = false)
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = DebugNotenDeclarationRiichiRuleModule.ID,
                actionId = DebugNotenDeclarationRuleDecisionResolver.REVEAL_TENPAI_OPTION,
                vocabulary = GameActionVocabulary(
                    labelKey = DebugMessageKeys.DECISION_REVEAL_TENPAI_LABEL,
                    descriptionKey = DebugMessageKeys.DECISION_REVEAL_TENPAI_DESCRIPTION,
                ),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = DebugNotenDeclarationRiichiRuleModule.ID,
                actionId = DebugNotenDeclarationRuleDecisionResolver.DECLARE_NOTEN_OPTION,
                vocabulary = GameActionVocabulary(
                    labelKey = DebugMessageKeys.DECISION_DECLARE_NOTEN_LABEL,
                    descriptionKey = DebugMessageKeys.DECISION_DECLARE_NOTEN_DESCRIPTION,
                ),
            ),
        )
    }

    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registry.register(MahjongAiStrategyDefinition(DebugScriptedAiStrategy.TSUMOGIRI_KEY) { DebugScriptedAiStrategy(declaresKanFirst = false) })
        registry.register(MahjongAiStrategyDefinition(DebugScriptedAiStrategy.KAN_FIRST_KEY) { DebugScriptedAiStrategy(declaresKanFirst = true) })
        registry.register(
            definition = MahjongAiStrategyDefinition(DebugScriptedAiStrategy.PULL_NORTH_FIRST_KEY) {
                DebugScriptedAiStrategy(declaresKanFirst = false, pullsNorthFirst = true)
            },
        )
        registry.register(MahjongAiStrategyDefinition(DebugScriptedAiStrategy.WIN_FIRST_KEY) { DebugScriptedAiStrategy(declaresKanFirst = false, winsFirst = true) })
    }

    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(DebugNotenDeclarationRuleDecisionResolver())
        DEBUG_RULE_MODULE_IDS.forEach { ruleModuleId ->
            if (ruleModuleId !in registry.registrationKeys) registry.register(DebugRuleDecisionResolver(ruleModuleId))
        }
    }

    override fun registerWinRoundContinuationResolvers(registry: WinRoundContinuationResolverRegistrar) {
        DEBUG_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(DebugWinRoundContinuationResolver(ruleModuleId = ruleModuleId, state = winRoundContinuationState))
        }
    }

    private companion object {
        /** 補上 debug 規則選擇與胡牌後本局繼續流程的規則模組。 */
        val DEBUG_RULE_MODULE_IDS: List<String> = listOf(
            BuiltInRuleModuleIds.RIICHI,
            BuiltInRuleModuleIds.RIICHI_THREE_PLAYER,
            BuiltInRuleModuleIds.TAIWAN,
            DebugAutoNorthRiichiRuleModule.ID,
            DebugWinnerDealerRiichiRuleModule.ID,
            DebugNotenDeclarationRiichiRuleModule.ID,
        )

        /** 沿用日麻結算、演出與 Minecraft 呈現的開發用規則模組。 */
        val DEBUG_VARIANT_RULE_MODULE_IDS: List<String> = listOf(
            DebugAutoNorthRiichiRuleModule.ID,
            DebugWinnerDealerRiichiRuleModule.ID,
            DebugNotenDeclarationRiichiRuleModule.ID,
        )
    }
}
