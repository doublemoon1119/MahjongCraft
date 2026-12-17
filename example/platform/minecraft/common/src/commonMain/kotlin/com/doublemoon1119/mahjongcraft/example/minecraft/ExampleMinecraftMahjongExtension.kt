package com.doublemoon1119.mahjongcraft.example.minecraft

import com.doublemoon1119.mahjongcraft.example.ExampleMahjongExtension
import com.doublemoon1119.mahjongcraft.example.ai.ExampleAiStrategyIds
import com.doublemoon1119.mahjongcraft.example.minecraft.character.ExampleCharacters
import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.ExamplePairingTableProps
import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.examplePairingCatalogue
import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.registerExamplePairingRoundInfo
import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.registerExamplePairingSettlementTemplates
import com.doublemoon1119.mahjongcraft.example.minecraft.room.examplePairingGameConfigPresentation
import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleMinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.example.minecraft.tile.registerExampleTileAssets
import com.doublemoon1119.mahjongcraft.example.minecraft.tile.registerExampleTileEmojis
import com.doublemoon1119.mahjongcraft.example.minecraft.tile.registerExampleTileLabels
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.ai.v0.AiStrategyDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiCharacterRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiStrategyDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PublicPlayerIndicatorDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleCatalogueRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TablePropDescriberRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileEmojiRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileLabelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition

/** 結合共用範例與 Minecraft 呈現的入口，供各版本與 loader 的轉接層繼承。 */
open class ExampleMinecraftMahjongExtension :
    ExampleMahjongExtension(),
    MinecraftMahjongExtension {
    /** 登記描述，不要求原生實體、世界或 client 類別已初始化。 */
    override fun registerAiCharacters(registry: AiCharacterRegistrar) {
        ExampleCharacters.definitions().forEach(registry::register)
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(examplePairingGameConfigPresentation())
    }

    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(examplePairingCatalogue())
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registerExamplePairingSettlementTemplates(registry)
    }

    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registerExamplePairingRoundInfo(registry)
    }

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registerExampleTileAssets(registry)
    }

    override fun registerTileLabels(registry: TileLabelRegistrar) {
        registerExampleTileLabels(registry)
    }

    override fun registerTileEmojis(registry: TileEmojiRegistrar) {
        registerExampleTileEmojis(registry)
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(ExamplePairingIds.RULE_MODULE, ExampleMinecraftMessageKeys.RULE_NAME))
    }

    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(ExamplePairingIds.INVERTED_ONE_MAN, ExampleMinecraftMessageKeys.TILE_INVERTED_ONE_MAN))
    }

    override fun registerAiStrategyDisplayNames(registry: AiStrategyDisplayNameRegistrar) {
        registry.register(AiStrategyDisplayNameDefinition(ExampleAiStrategyIds.TSUMOGIRI, ExampleMinecraftMessageKeys.AI_NAME))
        registry.register(AiStrategyDisplayNameDefinition(ExampleAiStrategyIds.CAUTIOUS, ExampleMinecraftMessageKeys.AI_CAUTIOUS_NAME))
    }

    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = ExamplePairingIds.RULE_MODULE,
                actionId = ExamplePairingIds.REVEAL_HAND_ACTION,
                vocabulary = GameActionVocabulary(
                    labelKey = ExampleMinecraftMessageKeys.REVEAL_HAND,
                    order = 50,
                    descriptionKey = ExampleMinecraftMessageKeys.REVEAL_HAND_DESCRIPTION,
                    cardBodyKey = ExampleMinecraftMessageKeys.REVEAL_HAND_CARD_BODY,
                    cardHintKey = ExampleMinecraftMessageKeys.REVEAL_HAND_CARD_HINT,
                    replayMarker = GameActionReplayMarker.DECLARATION,
                ),
            ),
        )
    }

    override fun registerPublicPlayerIndicatorDisplays(registry: PublicPlayerIndicatorDisplayRegistrar) {
        registry.register(
            definition = PublicPlayerIndicatorDisplayDefinition(
                id = ExamplePairingIds.HAND_REVEALED_INDICATOR,
                display = PublicPlayerIndicatorDisplay(ExampleMinecraftMessageKeys.HAND_REVEALED),
            ),
        )
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(ExamplePairingIds.EXHAUSTIVE_DRAW, ExampleMinecraftMessageKeys.EXHAUSTIVE_DRAW))
    }

    override fun registerTablePropDescribers(registry: TablePropDescriberRegistrar) {
        registry.register(TablePropDescriberDefinition(ExamplePairingIds.RULE_MODULE, ExamplePairingTableProps))
    }
}
