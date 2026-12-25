package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlRuleDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlDisplayOrders
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.RuleDecisionDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileAreaDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileReplacementDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AutomaticControlDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameAchievementResolverRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HistoryTileSetAsideDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleCatalogueRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleDecisionDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TableTileLayoutProfileRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinCelebrationShowcaseRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRuleTemplateBindingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.BuiltInMinecraftTileAppearanceIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftRuleTileAppearanceDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileAssetDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic.GuobiaoAutomaticControlIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement.GuobiaoGameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue.GuobiaoCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoTranslationKeys

/** 自動補花在自動操作清單中的順序，排在自動打出摸到的牌之後。 */
private const val AUTO_REPLACE_FLOWERS_DISPLAY_ORDER: Int = BuiltInAutomaticControlDisplayOrders.AUTO_TSUMOGIRI + 10

/** 補花語音的播放音量。 */
internal const val FLOWER_VOICE_VOLUME: Float = 0.6f

/**
 * 國標麻將的 Minecraft 呈現整合，與平台無關的國標麻將 extension 使用同一個 extension ID。
 *
 * 包含花牌的貼圖與牌名、牌桌上的文字與語音、和牌結算版面、大牌展示與成就，以及規則名稱、設定畫面與規則手冊。
 */
object GuobiaoMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("guobiao")

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(MinecraftRuleTileAppearanceDefinition(GuobiaoRuleModuleIds.GUOBIAO, BuiltInMinecraftTileAppearanceIds.DEFAULT))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.SPRING, "flower_spring"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.SUMMER, "flower_summer"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.AUTUMN, "flower_autumn"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.WINTER, "flower_winter"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.PLUM, "flower_plum"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.ORCHID, "flower_orchid"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.BAMBOO, "flower_bamboo"))
        registry.register(MinecraftTileAssetDefinition(GuobiaoTileTypes.CHRYSANTHEMUM, "flower_chrysanthemum"))
    }

    /** 花牌以文字列出時（例如牌譜的補花紀錄）顯示牌名。 */
    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.SPRING, GuobiaoTranslationKeys.TILE_SPRING))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.SUMMER, GuobiaoTranslationKeys.TILE_SUMMER))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.AUTUMN, GuobiaoTranslationKeys.TILE_AUTUMN))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.WINTER, GuobiaoTranslationKeys.TILE_WINTER))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.PLUM, GuobiaoTranslationKeys.TILE_PLUM))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.ORCHID, GuobiaoTranslationKeys.TILE_ORCHID))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.BAMBOO, GuobiaoTranslationKeys.TILE_BAMBOO))
        registry.register(TileDisplayNameDefinition(GuobiaoTileTypes.CHRYSANTHEMUM, GuobiaoTranslationKeys.TILE_CHRYSANTHEMUM))
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoTranslationKeys.RULE_NAME))
    }

    /** 登記補花的名稱與說明。吃、碰、槓、和牌與自摸使用共用預設的說法。 */
    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = GuobiaoRuleModuleIds.GUOBIAO,
                actionId = GuobiaoGameAction.RevealFlower.id,
                vocabulary = GameActionVocabulary(
                    labelKey = GuobiaoTranslationKeys.ACTION_REVEAL_FLOWER,
                    order = REVEAL_FLOWER_ACTION_ORDER,
                    descriptionKey = GuobiaoTranslationKeys.ACTION_REVEAL_FLOWER_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.MELD,
                ),
            ),
        )
    }

    /** 自動補花只有國標麻將使用，排在共用的自動操作之後。 */
    override fun registerAutomaticControlDisplays(registry: AutomaticControlDisplayRegistrar) {
        registry.register(
            definition = AutomaticControlRuleDisplayDefinition(
                ruleModuleId = GuobiaoRuleModuleIds.GUOBIAO,
                controlId = GuobiaoAutomaticControlIds.AUTO_REPLACE_FLOWERS,
                display = AutomaticControlDisplay(
                    labelTranslationKey = GuobiaoTranslationKeys.AUTOMATIC_CONTROL_REPLACE_FLOWERS,
                    descriptionTranslationKey = GuobiaoTranslationKeys.AUTOMATIC_CONTROL_REPLACE_FLOWERS_DESCRIPTION,
                    displayOrder = AUTO_REPLACE_FLOWERS_DISPLAY_ORDER,
                ),
            ),
        )
    }

    /** 開局詢問要不要補花的步驟與留著的選項。補花的選項沿用補花動作的名稱。 */
    override fun registerRuleDecisionDisplayNames(registry: RuleDecisionDisplayNameRegistrar) {
        registry.register(
            definition = RuleDecisionDisplayNameDefinition(
                id = GuobiaoFlowerRuleDecisionIds.CHOOSE_OPENING_FLOWERS,
                translationKey = GuobiaoTranslationKeys.DECISION_OPENING_FLOWERS,
                descriptionTranslationKey = GuobiaoTranslationKeys.DECISION_OPENING_FLOWERS_DESCRIPTION,
            ),
        )
        registry.register(RuleDecisionDisplayNameDefinition(GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS, GuobiaoTranslationKeys.DECISION_REPLACE_ALL_FLOWERS))
        registry.register(RuleDecisionDisplayNameDefinition(GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER, GuobiaoTranslationKeys.DECISION_REPLACE_ONE_FLOWER))
        registry.register(RuleDecisionDisplayNameDefinition(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS, GuobiaoTranslationKeys.DECISION_KEEP_FLOWERS))
    }

    /** 登記聽牌提示中番數不足的文字。可以和牌的狀態使用共用預設。 */
    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        listOf(
            GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to GuobiaoTranslationKeys.HUD_WIN_TSUMO_ONLY,
            GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to GuobiaoTranslationKeys.HUD_WIN_BELOW_MINIMUM,
        ).forEach { (statusId, translationKey) ->
            registry.register(DecisionStatusDisplayNameDefinition(GuobiaoRuleModuleIds.GUOBIAO, statusId, translationKey))
        }
    }

    /** 局況資訊：圈風與局數，以及牌牆剩餘張數。剩餘張數使用內建的 [BuiltInRoundInfoLineKeys.WALL_REMAINING]。 */
    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(GUOBIAO_ROUND_TITLE_LINE, RoundInfoLineDisplay(GuobiaoTranslationKeys.ROUND_INFO_TITLE)))
        registry.register(RoundInfoLineDisplayDefinition(GUOBIAO_TABLE_WIND_LINE, RoundInfoLineDisplay(GuobiaoTranslationKeys.ROUND_INFO_TABLE_WIND)))
        registry.register(RoundInfoLineDisplayDefinition(GUOBIAO_TABLE_HAND_LINE, RoundInfoLineDisplay(GuobiaoTranslationKeys.ROUND_INFO_TABLE_HAND)))
        registry.register(RoundInfoLineProviderDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRoundInfoLines))
    }

    /** 登記國標麻將吃、碰、槓、和牌、自摸與補花的宣告語音。補花在開局常連續出現，音量比其他宣告小。 */
    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        listOf(
            BuiltInGameActionSoundIds.CHI to GuobiaoGameActionVoiceSoundIds.CHI,
            BuiltInGameActionSoundIds.PON to GuobiaoGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to GuobiaoGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to GuobiaoGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to GuobiaoGameActionVoiceSoundIds.TSUMO,
            GuobiaoGameAction.RevealFlower.id to GuobiaoGameActionVoiceSoundIds.FLOWER,
            BuiltInGameActionSoundIds.TILE_REPLACEMENT to GuobiaoGameActionVoiceSoundIds.FLOWER,
        ).forEach { (actionId, soundId) ->
            val volume = if (soundId == GuobiaoGameActionVoiceSoundIds.FLOWER) FLOWER_VOICE_VOLUME else 1.0f
            registry.register(GameActionSoundDefinition(GuobiaoRuleModuleIds.GUOBIAO, actionId, GameActionSoundPresentation(soundId, volume)))
        }
    }

    /** 花牌區在牌譜上標示為「花牌」，補花流程稱為「補花」。 */
    override fun registerHistoryTileSetAsideDisplays(registry: HistoryTileSetAsideDisplayRegistrar) {
        registry.register(HistoryTileAreaDisplayDefinition(GuobiaoPlayerTileAreaIds.FLOWERS, GuobiaoTranslationKeys.HISTORY_TILE_AREA_FLOWERS))
        registry.register(HistoryTileReplacementDisplayDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoTranslationKeys.HISTORY_REPLACEMENT))
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(GuobiaoExhaustiveDrawReason.Normal.id, BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL))
        registry.register(
            definition = ExhaustiveDrawReasonDisplayNameDefinition(
                reasonId = GuobiaoExhaustiveDrawReason.NoReplacementTile.id,
                translationKey = GuobiaoTranslationKeys.EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
            ),
        )
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(GuobiaoWinSettlementTemplates.TEMPLATE)
        registry.register(WinSettlementRuleTemplateBindingDefinition(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoWinSettlementTemplates.TEMPLATE_KEY))
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(GuobiaoWinSettlementTemplates.FLOWERS_LABEL) {
                PresentationValue.TextValue(GuobiaoTranslationKeys.SETTLEMENT_FLOWERS)
            },
        )
        GuobiaoWinSettlementTemplates.EXTENSION_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> snapshot.extensionField(fieldId) })
        }
        registry.register(WinSettlementDetailTextFormatterDefinition(GuobiaoWinSettlementIds.FAN_FIELD, GuobiaoWinSettlementDetailTexts.fanText))
        registry.register(WinSettlementDetailTextFormatterDefinition(GuobiaoWinSettlementIds.FAN_TOTAL_FIELD, GuobiaoWinSettlementDetailTexts.fanTotalText))
    }

    override fun registerWinCelebrationShowcases(registry: WinCelebrationShowcaseRegistrar) {
        guobiaoWinCelebrationShowcases().forEach(registry::register)
    }

    override fun registerGameAchievementResolvers(registry: GameAchievementResolverRegistrar) {
        registry.register(GuobiaoGameAchievementResolver())
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(guobiaoGameConfigPresentation())
    }

    /** 登記國標麻將的基本玩法與全部番種說明。 */
    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(GuobiaoCatalogueProvider())
    }

    /** 使用標準的桌面牌位：副露放在桌角，被吃碰的牌依來源方向橫放。一位玩家最多補出一副牌的全部花牌。 */
    override fun registerTableTileLayoutProfiles(registry: TableTileLayoutProfileRegistrar) {
        registry.register(
            definition = TableTileLayoutProfileDefinition(
                ruleModuleId = GuobiaoRuleModuleIds.GUOBIAO,
                profile = TableTileLayoutProfile.STANDARD,
                setAsideTileLimit = GuobiaoTileTypes.ALL.size,
            ),
        )
    }
}

/** 國標麻將的局況資訊行。 */
internal object GuobiaoRoundInfoLines : RoundInfoLineProvider {
    override fun buildLines(tableState: TableState): List<RoundInfoLine> = listOf(
        RoundInfoLine(GUOBIAO_ROUND_TITLE_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind), RoundInfoArgument.Number(tableState.localRoundNumber))),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )

    override fun buildTableLines(tableState: TableState): List<RoundInfoLine> = listOf(
        RoundInfoLine(GUOBIAO_TABLE_WIND_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind))),
        RoundInfoLine(GUOBIAO_TABLE_HAND_LINE, listOf(RoundInfoArgument.Number(tableState.localRoundNumber))),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )
}

/** 桌面局況面板的圈風行。 */
internal const val GUOBIAO_TABLE_WIND_LINE: String = "mahjongcraft:guobiao/table_wind"

/** 桌面局況面板的局數行。 */
internal const val GUOBIAO_TABLE_HAND_LINE: String = "mahjongcraft:guobiao/table_hand"

/** 圈風與局數行。 */
internal const val GUOBIAO_ROUND_TITLE_LINE: String = "mahjongcraft:guobiao/round_title"

/** 公開花牌在操作卡中的順序。 */
private const val REVEAL_FLOWER_ACTION_ORDER: Int = 8
