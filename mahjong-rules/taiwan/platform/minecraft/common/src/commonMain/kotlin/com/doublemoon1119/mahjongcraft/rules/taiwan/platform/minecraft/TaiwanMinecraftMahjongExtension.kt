package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileAreaDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileReplacementDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameAchievementResolverRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HistoryTileSetAsideDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerStatisticsItemDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PublicPlayerIndicatorDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundOutcomeDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleCatalogueRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TableTileLayoutProfileRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinCelebrationShowcaseRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.RoundOutcomeDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRuleTemplateBindingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsBadgeDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsWinDisplayDefinition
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.action.TaiwanGameAction
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanReadyKind
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.achievement.TaiwanGameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.catalogue.TaiwanCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanTranslationKeys

/** 補花語音的播放音量。 */
internal const val FLOWER_VOICE_VOLUME: Float = 0.6f

/**
 * 台麻的 Minecraft 呈現整合，與平台無關的台麻 extension 使用同一個 extension ID。
 *
 * 包含花牌的貼圖、表情與標籤，以及規則名稱與設定畫面。
 */
object TaiwanMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("taiwan")

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(MinecraftRuleTileAppearanceDefinition(TaiwanRuleModuleIds.TAIWAN, BuiltInMinecraftTileAppearanceIds.DEFAULT))
        registerFlowerAssets(registry)
    }

    /**
     * 登記台灣麻將花牌的圖片。
     *
     * @param registry 要登記的牌面圖片 registry。
     */
    @RemoveIn("0.5.0", "Use FlowerTiles in the rule, keep its seat winds, and read taiwan/* tiles of older saves and replays.")
    @Suppress("DEPRECATION")
    private fun registerFlowerAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.SPRING, "flower_spring"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.SUMMER, "flower_summer"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.AUTUMN, "flower_autumn"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.WINTER, "flower_winter"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.PLUM, "flower_plum"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.ORCHID, "flower_orchid"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.BAMBOO, "flower_bamboo"))
        registry.register(MinecraftTileAssetDefinition(TaiwanTileTypes.CHRYSANTHEMUM, "flower_chrysanthemum"))
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanTranslationKeys.RULE_NAME))
    }

    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                actionId = TaiwanGameAction.RevealFlower.id,
                vocabulary = GameActionVocabulary(
                    labelKey = TaiwanTranslationKeys.ACTION_REVEAL_FLOWER,
                    order = REVEAL_FLOWER_ACTION_ORDER,
                    descriptionKey = TaiwanTranslationKeys.ACTION_REVEAL_FLOWER_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.MELD,
                ),
            ),
        )
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                actionId = TaiwanGameAction.DeclareReady.id,
                vocabulary = GameActionVocabulary(
                    labelKey = TaiwanTranslationKeys.ACTION_DECLARE_READY,
                    order = DECLARE_READY_ACTION_ORDER,
                    descriptionKey = TaiwanTranslationKeys.ACTION_DECLARE_READY_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.DECLARATION,
                ),
            ),
        )
        // 台灣麻將把胡別人打出的牌說成「胡牌」，不是「榮和」。
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                actionId = BuiltInGameActionIds.RON,
                vocabulary = GameActionVocabulary(labelKey = TaiwanTranslationKeys.ACTION_HU, messageKey = TaiwanTranslationKeys.ACTION_HU_MESSAGE, order = HU_ACTION_ORDER),
            ),
        )
    }

    /** 登記台灣麻將的過水與等待牌胡牌資格文字。可以胡牌的狀態改用台麻說法。 */
    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        listOf(
            TaiwanDiscardReadinessAnalyzer.StatusIds.PASSED_WIN to TaiwanTranslationKeys.HUD_PASSED_WIN,
            WaitingTileAvailabilityIds.WIN_AVAILABLE to TaiwanTranslationKeys.HUD_WIN_AVAILABLE,
            TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to TaiwanTranslationKeys.HUD_WIN_TSUMO_ONLY,
            TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to TaiwanTranslationKeys.HUD_WIN_BELOW_MINIMUM,
            TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_NOT_AVAILABLE to TaiwanTranslationKeys.HUD_WIN_NOT_AVAILABLE,
        ).forEach { (statusId, translationKey) ->
            registry.register(DecisionStatusDisplayNameDefinition(TaiwanRuleModuleIds.TAIWAN, statusId, translationKey))
        }
    }

    override fun registerPlayerStatisticsItemDisplays(registry: PlayerStatisticsItemDisplayRegistrar) {
        registry.register(PlayerStatisticsItemDisplayDefinition(TaiwanStatisticsItems.WIN_TAI, PlayerStatisticsItemDisplay(TaiwanTranslationKeys.STATISTICS_WIN_TAI, TaiwanTranslationKeys.STATISTICS_WIN_TAI_TOOLTIP)))
        registry.registerBadges(StatisticsBadgeDisplayDefinition(ruleModuleId = TaiwanRuleModuleIds.TAIWAN, rootAdvancementId = "mahjongcraft:taiwan/root"))
        registry.registerWin(
            definition = StatisticsWinDisplayDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                patternsNameKey = TaiwanTranslationKeys.STATISTICS_PATTERNS,
                sizeText = { quantities -> quantities[TaiwanWinSettlementIds.TAI_TOTAL_FIELD]?.let(TaiwanWinSettlementDetailTexts.taiTotalText::quantities) },
            ),
        )
    }

    /** 宣告聽牌的種類與莊家連莊次數的公開標示。 */
    override fun registerPublicPlayerIndicatorDisplays(registry: PublicPlayerIndicatorDisplayRegistrar) {
        listOf(
            TaiwanReadyKind.GENERAL.indicatorId to TaiwanTranslationKeys.INDICATOR_READY,
            TaiwanReadyKind.HEAVENLY.indicatorId to TaiwanTranslationKeys.INDICATOR_HEAVENLY_READY,
            TaiwanReadyKind.EARTHLY.indicatorId to TaiwanTranslationKeys.INDICATOR_EARTHLY_READY,
        ).forEach { (indicatorId, translationKey) ->
            registry.register(PublicPlayerIndicatorDisplayDefinition(indicatorId, PublicPlayerIndicatorDisplay(translationKey)))
        }
        registry.register(PublicPlayerIndicatorDisplayDefinition(TaiwanPublicIndicatorIds.DEALER_STREAK, PublicPlayerIndicatorDisplay(TaiwanTranslationKeys.INDICATOR_DEALER_STREAK)))
    }

    /** 局況資訊：圈風與局數、連莊一次以上時的連莊次數，以及活牌剩餘張數。剩餘張數使用內建的 [BuiltInRoundInfoLineKeys.WALL_REMAINING]。 */
    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(TAIWAN_ROUND_TITLE_LINE, RoundInfoLineDisplay(TaiwanTranslationKeys.ROUND_INFO_TITLE)))
        registry.register(RoundInfoLineDisplayDefinition(TAIWAN_TABLE_WIND_LINE, RoundInfoLineDisplay(TaiwanTranslationKeys.ROUND_INFO_TABLE_WIND)))
        registry.register(RoundInfoLineDisplayDefinition(TAIWAN_TABLE_HAND_LINE, RoundInfoLineDisplay(TaiwanTranslationKeys.ROUND_INFO_TABLE_HAND)))
        registry.register(RoundInfoLineDisplayDefinition(TAIWAN_DEALER_STREAK_LINE, RoundInfoLineDisplay(TaiwanTranslationKeys.ROUND_INFO_DEALER_STREAK)))
        registry.register(RoundInfoLineProviderDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanRoundInfoLines))
    }

    /** 登記台灣麻將吃、碰、槓、胡牌、自摸、宣告聽牌與補花的宣告語音。補花在開局常連續出現，音量比其他宣告小。 */
    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        listOf(
            BuiltInGameActionSoundIds.CHI to TaiwanGameActionVoiceSoundIds.CHI,
            BuiltInGameActionSoundIds.PON to TaiwanGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to TaiwanGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to TaiwanGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to TaiwanGameActionVoiceSoundIds.TSUMO,
            TaiwanGameAction.DeclareReady.id to TaiwanGameActionVoiceSoundIds.READY,
            TaiwanGameAction.RevealFlower.id to TaiwanGameActionVoiceSoundIds.FLOWER,
            BuiltInGameActionSoundIds.TILE_REPLACEMENT to TaiwanGameActionVoiceSoundIds.FLOWER,
        ).forEach { (actionId, soundId) ->
            val volume = if (soundId == TaiwanGameActionVoiceSoundIds.FLOWER) FLOWER_VOICE_VOLUME else 1.0f
            registry.register(GameActionSoundDefinition(TaiwanRuleModuleIds.TAIWAN, actionId, GameActionSoundPresentation(soundId, volume)))
        }
    }

    /** 依正式結算與花牌結果判定台灣麻將專屬進度。 */
    override fun registerGameAchievementResolvers(registry: GameAchievementResolverRegistrar) {
        registry.register(TaiwanGameAchievementResolver())
    }

    /** 花牌區在牌譜上標示為「花牌」，補花流程稱為「補花」。 */
    override fun registerHistoryTileSetAsideDisplays(registry: HistoryTileSetAsideDisplayRegistrar) {
        registry.register(HistoryTileAreaDisplayDefinition(TaiwanPlayerTileAreaIds.FLOWERS, TaiwanTranslationKeys.HISTORY_TILE_AREA_FLOWERS))
        registry.register(HistoryTileReplacementDisplayDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanTranslationKeys.HISTORY_REPLACEMENT))
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(TaiwanExhaustiveDrawReason.Normal.id, BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL))
        registry.register(
            definition = ExhaustiveDrawReasonDisplayNameDefinition(
                reasonId = TaiwanExhaustiveDrawReason.NoSupplementalTile.id,
                translationKey = TaiwanTranslationKeys.EXHAUSTIVE_DRAW_NO_SUPPLEMENTAL_TILE,
            ),
        )
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(TaiwanExhaustiveDrawReason.FourKans.id, TaiwanTranslationKeys.EXHAUSTIVE_DRAW_FOUR_KANS))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(TaiwanExhaustiveDrawReason.FourWinds.id, TaiwanTranslationKeys.EXHAUSTIVE_DRAW_FOUR_WINDS))
    }

    override fun registerRoundOutcomeDisplayNames(registry: RoundOutcomeDisplayNameRegistrar) {
        registry.register(RoundOutcomeDisplayNameDefinition(TaiwanRoundOutcomeIds.EIGHT_FLOWERS, TaiwanTranslationKeys.OUTCOME_EIGHT_FLOWERS))
        registry.register(RoundOutcomeDisplayNameDefinition(TaiwanRoundOutcomeIds.SEVEN_FLOWERS, TaiwanTranslationKeys.OUTCOME_SEVEN_FLOWERS))
    }

    override fun registerWinCelebrationShowcases(registry: WinCelebrationShowcaseRegistrar) {
        taiwanWinCelebrationShowcases().forEach(registry::register)
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(TaiwanWinSettlementTemplates.TEMPLATE)
        registry.register(WinSettlementRuleTemplateBindingDefinition(TaiwanRuleModuleIds.TAIWAN, TaiwanWinSettlementTemplates.TEMPLATE_KEY))
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(TaiwanWinSettlementTemplates.FLOWERS_LABEL) {
                PresentationValue.TextValue(TaiwanTranslationKeys.SETTLEMENT_FLOWERS)
            },
        )
        TaiwanWinSettlementTemplates.EXTENSION_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> snapshot.extensionField(fieldId) })
        }
        registry.register(
            definition = WinSettlementDetailTextFormatterDefinition(
                fieldId = TaiwanWinSettlementIds.TAI_FIELD,
                formatter = TaiwanWinSettlementDetailTexts.taiText,
            ),
        )
        registry.register(
            definition = WinSettlementDetailTextFormatterDefinition(
                fieldId = TaiwanWinSettlementIds.TAI_TOTAL_FIELD,
                formatter = TaiwanWinSettlementDetailTexts.taiTotalText,
            ),
        )
        registry.register(
            definition = WinSettlementDetailTextFormatterDefinition(
                fieldId = TaiwanWinSettlementIds.DEALER_TAI_TOTAL_FIELD,
                formatter = TaiwanWinSettlementDetailTexts.dealerTaiTotalText,
            ),
        )
    }

    /** 花牌以文字列出時（例如牌譜的補花紀錄）顯示牌名。 */
    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registerFlowerNames(registry)
    }

    /**
     * 登記台灣麻將花牌的牌名。
     *
     * @param registry 要登記的牌名 registry。
     */
    @RemoveIn("0.5.0", "Use FlowerTiles in the rule, keep its seat winds, and read taiwan/* tiles of older saves and replays.")
    @Suppress("DEPRECATION")
    private fun registerFlowerNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.SPRING, TaiwanTranslationKeys.TILE_SPRING))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.SUMMER, TaiwanTranslationKeys.TILE_SUMMER))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.AUTUMN, TaiwanTranslationKeys.TILE_AUTUMN))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.WINTER, TaiwanTranslationKeys.TILE_WINTER))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.PLUM, TaiwanTranslationKeys.TILE_PLUM))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.ORCHID, TaiwanTranslationKeys.TILE_ORCHID))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.BAMBOO, TaiwanTranslationKeys.TILE_BAMBOO))
        registry.register(TileDisplayNameDefinition(TaiwanTileTypes.CHRYSANTHEMUM, TaiwanTranslationKeys.TILE_CHRYSANTHEMUM))
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(taiwanGameConfigPresentation())
    }

    /** 登記台灣麻將預設台表、特殊胡牌與流局說明。 */
    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(TaiwanCatalogueProvider())
    }

    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    override fun registerTableTileLayoutProfiles(registry: TableTileLayoutProfileRegistrar) {
        // 一位玩家最多補出一副牌的全部花牌。
        registry.register(
            definition = TableTileLayoutProfileDefinition(
                ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
                profile = TAIWAN_TABLE_TILE_LAYOUT,
                setAsideTileLimit = TaiwanTileTypes.ALL.size,
            ),
        )
    }
}

/** 台灣麻將的局況資訊行。 */
internal object TaiwanRoundInfoLines : RoundInfoLineProvider {
    override fun buildLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(TAIWAN_ROUND_TITLE_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind), RoundInfoArgument.Number(tableState.localRoundNumber))),
        dealerStreakLine(tableState),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )

    override fun buildTableLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(TAIWAN_TABLE_WIND_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind))),
        RoundInfoLine(TAIWAN_TABLE_HAND_LINE, listOf(RoundInfoArgument.Number(tableState.localRoundNumber))),
        dealerStreakLine(tableState),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )

    /**
     * 連莊次數行。
     *
     * @param tableState 目前桌況。
     * @return 連莊次數行。沒有連莊時為 null。
     */
    private fun dealerStreakLine(tableState: TableState): RoundInfoLine? = RoundInfoLine(TAIWAN_DEALER_STREAK_LINE, listOf(RoundInfoArgument.Number(tableState.comboCount)))
        .takeIf { tableState.comboCount > 0 }
}

/** 桌面局況面板的圈風行。 */
internal const val TAIWAN_TABLE_WIND_LINE: String = "mahjongcraft:taiwan/table_wind"

/** 桌面局況面板的局數行。 */
internal const val TAIWAN_TABLE_HAND_LINE: String = "mahjongcraft:taiwan/table_hand"

/** 圈風與局數行。 */
internal const val TAIWAN_ROUND_TITLE_LINE: String = "mahjongcraft:taiwan/round_title"

/** 連莊次數行。 */
internal const val TAIWAN_DEALER_STREAK_LINE: String = "mahjongcraft:taiwan/dealer_streak"

/** 宣告聽牌在操作卡中的順序，與日麻立直相同。 */
private const val DECLARE_READY_ACTION_ORDER: Int = 5

/**
 * 台灣麻將的桌面牌位：牌牆往桌心移動、往左錯開，並斜擺 8.4375 度（6/256 圈）形成風車形，副露放在牌牆與手牌之間、全部直立，
 * 加槓四張一列，牌河散放在桌子中央。
 * 散放的牌河看不出打出順序，所以標示最後打出的牌。
 */
private val TAIWAN_TABLE_TILE_LAYOUT = TableTileLayoutProfile(
    wallInset = 0.105,
    wallStagger = TableWallStagger.LEFT,
    wallYaw = 8.4375,
    meldArea = TableMeldArea.BETWEEN_WALL_AND_HAND,
    claimedTileSideways = false,
    addedKan = TableAddedKanPlacement.IN_ROW,
    discardArea = TableDiscardArea.SCATTERED,
    highlightsLatestDiscard = true,
)

/** 胡牌在操作卡中的順序，與其他規則的榮和相同。 */
private const val HU_ACTION_ORDER: Int = 3

/** 公開花牌在操作卡中的順序。 */
private const val REVEAL_FLOWER_ACTION_ORDER: Int = 8
