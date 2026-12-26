package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.RuleDecisionDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileAreaDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileReplacementDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameAchievementResolverRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HistoryTileSetAsideDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundOutcomeDisplayNameRegistrar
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.RoundOutcomeDisplayNameDefinition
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
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HongKongGameAction
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement.HongKongGameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue.HongKongCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongTranslationKeys

/** 補花語音的播放音量。 */
internal const val FLOWER_VOICE_VOLUME: Float = 0.6f

/**
 * 香港麻將的 Minecraft 呈現整合，與平台無關的香港麻將 extension 使用同一個 extension ID。
 *
 * 包含花牌的貼圖與牌名、牌桌上的文字與語音、食糊結算版面、例牌展示與成就，以及規則名稱、設定畫面與規則手冊。
 */
object HongKongMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("hongkong")

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(MinecraftRuleTileAppearanceDefinition(HongKongRuleModuleIds.HONG_KONG, BuiltInMinecraftTileAppearanceIds.DEFAULT))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.SPRING, "flower_spring"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.SUMMER, "flower_summer"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.AUTUMN, "flower_autumn"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.WINTER, "flower_winter"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.PLUM, "flower_plum"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.ORCHID, "flower_orchid"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.BAMBOO, "flower_bamboo"))
        registry.register(MinecraftTileAssetDefinition(HongKongTileTypes.CHRYSANTHEMUM, "flower_chrysanthemum"))
    }

    /** 花牌以文字列出時（例如牌譜的補花紀錄）顯示牌名。 */
    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.SPRING, HongKongTranslationKeys.TILE_SPRING))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.SUMMER, HongKongTranslationKeys.TILE_SUMMER))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.AUTUMN, HongKongTranslationKeys.TILE_AUTUMN))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.WINTER, HongKongTranslationKeys.TILE_WINTER))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.PLUM, HongKongTranslationKeys.TILE_PLUM))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.ORCHID, HongKongTranslationKeys.TILE_ORCHID))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.BAMBOO, HongKongTranslationKeys.TILE_BAMBOO))
        registry.register(TileDisplayNameDefinition(HongKongTileTypes.CHRYSANTHEMUM, HongKongTranslationKeys.TILE_CHRYSANTHEMUM))
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongTranslationKeys.RULE_NAME))
    }

    /** 登記補花的名稱與說明，並把吃與和改成「上」與「食糊」。碰、槓與自摸使用共用預設的說法。 */
    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = HongKongRuleModuleIds.HONG_KONG,
                actionId = HongKongGameAction.RevealFlower.id,
                vocabulary = GameActionVocabulary(
                    labelKey = HongKongTranslationKeys.ACTION_REVEAL_FLOWER,
                    order = REVEAL_FLOWER_ACTION_ORDER,
                    descriptionKey = HongKongTranslationKeys.ACTION_REVEAL_FLOWER_DESCRIPTION,
                    replayMarker = GameActionReplayMarker.MELD,
                ),
            ),
        )
        listOf(
            BuiltInGameActionIds.CHI to GameActionVocabulary(HongKongTranslationKeys.ACTION_CHOW, HongKongTranslationKeys.ACTION_CHOW_MESSAGE, order = CHOW_ACTION_ORDER),
            BuiltInGameActionIds.RON to GameActionVocabulary(HongKongTranslationKeys.ACTION_WIN, HongKongTranslationKeys.ACTION_WIN_MESSAGE, order = WIN_ACTION_ORDER),
        ).forEach { (actionId, vocabulary) ->
            registry.register(GameActionVocabularyDefinition(HongKongRuleModuleIds.HONG_KONG, actionId, vocabulary))
        }
    }

    /** 詢問是否花糊的步驟。食糊沿用自摸的名稱，放棄沿用跳過的名稱。 */
    override fun registerRuleDecisionDisplayNames(registry: RuleDecisionDisplayNameRegistrar) {
        registry.register(
            definition = RuleDecisionDisplayNameDefinition(
                id = HongKongFlowerRuleDecisionIds.FLOWER_WIN,
                translationKey = HongKongTranslationKeys.DECISION_FLOWER_WIN,
                descriptionTranslationKey = HongKongTranslationKeys.DECISION_FLOWER_WIN_DESCRIPTION,
            ),
        )
    }

    /** 登記聽牌提示中能否食糊的文字。 */
    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        listOf(
            WaitingTileAvailabilityIds.WIN_AVAILABLE to HongKongTranslationKeys.HUD_WIN_AVAILABLE,
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to HongKongTranslationKeys.HUD_WIN_TSUMO_ONLY,
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to HongKongTranslationKeys.HUD_WIN_BELOW_MINIMUM,
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_PASSED to HongKongTranslationKeys.HUD_WIN_PASSED,
        ).forEach { (statusId, translationKey) ->
            registry.register(DecisionStatusDisplayNameDefinition(HongKongRuleModuleIds.HONG_KONG, statusId, translationKey))
        }
    }

    /** 局況資訊：圈風與局數、連莊一次以上時的連莊次數，以及牌牆剩餘張數。剩餘張數使用內建的 [BuiltInRoundInfoLineKeys.WALL_REMAINING]。 */
    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(HONG_KONG_ROUND_TITLE_LINE, RoundInfoLineDisplay(HongKongTranslationKeys.ROUND_INFO_TITLE)))
        registry.register(RoundInfoLineDisplayDefinition(HONG_KONG_DEALER_STREAK_LINE, RoundInfoLineDisplay(HongKongTranslationKeys.ROUND_INFO_DEALER_STREAK)))
        registry.register(RoundInfoLineDisplayDefinition(HONG_KONG_TABLE_WIND_LINE, RoundInfoLineDisplay(HongKongTranslationKeys.ROUND_INFO_TABLE_WIND)))
        registry.register(RoundInfoLineDisplayDefinition(HONG_KONG_TABLE_HAND_LINE, RoundInfoLineDisplay(HongKongTranslationKeys.ROUND_INFO_TABLE_HAND)))
        registry.register(RoundInfoLineProviderDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongRoundInfoLines))
    }

    /** 登記香港麻將上、碰、槓、食糊、自摸與補花的宣告語音。補花在開局常連續出現，音量比其他宣告小。 */
    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        listOf(
            BuiltInGameActionSoundIds.CHI to HongKongGameActionVoiceSoundIds.CHI,
            BuiltInGameActionSoundIds.PON to HongKongGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to HongKongGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to HongKongGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to HongKongGameActionVoiceSoundIds.TSUMO,
            HongKongGameAction.RevealFlower.id to HongKongGameActionVoiceSoundIds.FLOWER,
            BuiltInGameActionSoundIds.TILE_REPLACEMENT to HongKongGameActionVoiceSoundIds.FLOWER,
        ).forEach { (actionId, soundId) ->
            val volume = if (soundId == HongKongGameActionVoiceSoundIds.FLOWER) FLOWER_VOICE_VOLUME else 1.0f
            registry.register(GameActionSoundDefinition(HongKongRuleModuleIds.HONG_KONG, actionId, GameActionSoundPresentation(soundId, volume)))
        }
    }

    /** 花牌區在牌譜上標示為「花牌」，補花流程稱為「補花」。 */
    override fun registerHistoryTileSetAsideDisplays(registry: HistoryTileSetAsideDisplayRegistrar) {
        registry.register(HistoryTileAreaDisplayDefinition(HongKongPlayerTileAreaIds.FLOWERS, HongKongTranslationKeys.HISTORY_TILE_AREA_FLOWERS))
        registry.register(HistoryTileReplacementDisplayDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongTranslationKeys.HISTORY_REPLACEMENT))
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(HongKongExhaustiveDrawReason.Normal.id, BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL))
        registry.register(
            definition = ExhaustiveDrawReasonDisplayNameDefinition(
                reasonId = HongKongExhaustiveDrawReason.NoReplacementTile.id,
                translationKey = HongKongTranslationKeys.EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
            ),
        )
    }

    override fun registerRoundOutcomeDisplayNames(registry: RoundOutcomeDisplayNameRegistrar) {
        registry.register(RoundOutcomeDisplayNameDefinition(HongKongRoundOutcomeIds.FLOWER_WIN, HongKongTranslationKeys.OUTCOME_FLOWER_WIN))
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(HongKongWinSettlementTemplates.TEMPLATE)
        registry.register(WinSettlementRuleTemplateBindingDefinition(HongKongRuleModuleIds.HONG_KONG, HongKongWinSettlementTemplates.TEMPLATE_KEY))
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(HongKongWinSettlementTemplates.FLOWERS_LABEL) {
                PresentationValue.TextValue(HongKongTranslationKeys.SETTLEMENT_FLOWERS)
            },
        )
        HongKongWinSettlementTemplates.EXTENSION_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> snapshot.extensionField(fieldId) })
        }
        registry.register(WinSettlementDetailTextFormatterDefinition(HongKongWinSettlementIds.FAN_FIELD, HongKongWinSettlementDetailTexts.fanText))
        registry.register(WinSettlementDetailTextFormatterDefinition(HongKongWinSettlementIds.FAN_TOTAL_FIELD, HongKongWinSettlementDetailTexts.fanTotalText))
    }

    override fun registerWinCelebrationShowcases(registry: WinCelebrationShowcaseRegistrar) {
        hongKongWinCelebrationShowcases().forEach(registry::register)
    }

    override fun registerGameAchievementResolvers(registry: GameAchievementResolverRegistrar) {
        registry.register(HongKongGameAchievementResolver())
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(hongKongGameConfigPresentation())
    }

    /** 登記香港麻將的基本玩法與全部番種說明。 */
    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(HongKongCatalogueProvider())
    }

    /** 使用標準的桌面牌位：副露放在桌角，被上碰的牌依來源方向橫放。一位玩家最多補出一副牌的全部花牌。 */
    override fun registerTableTileLayoutProfiles(registry: TableTileLayoutProfileRegistrar) {
        registry.register(
            definition = TableTileLayoutProfileDefinition(
                ruleModuleId = HongKongRuleModuleIds.HONG_KONG,
                profile = TableTileLayoutProfile.STANDARD,
                setAsideTileLimit = HongKongTileTypes.ALL.size,
            ),
        )
    }
}

/** 香港麻將的局況資訊行。 */
internal object HongKongRoundInfoLines : RoundInfoLineProvider {
    override fun buildLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(HONG_KONG_ROUND_TITLE_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind), RoundInfoArgument.Number(tableState.localRoundNumber))),
        dealerStreakLine(tableState),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )

    override fun buildTableLines(tableState: TableState): List<RoundInfoLine> = listOfNotNull(
        RoundInfoLine(HONG_KONG_TABLE_WIND_LINE, listOf(RoundInfoArgument.WindValue(tableState.prevalentWind))),
        RoundInfoLine(HONG_KONG_TABLE_HAND_LINE, listOf(RoundInfoArgument.Number(tableState.localRoundNumber))),
        dealerStreakLine(tableState),
        RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
    )

    /**
     * 連莊次數行。
     *
     * @param tableState 目前桌況。
     * @return 連莊次數行。沒有連莊時為 null。
     */
    private fun dealerStreakLine(tableState: TableState): RoundInfoLine? = RoundInfoLine(HONG_KONG_DEALER_STREAK_LINE, listOf(RoundInfoArgument.Number(tableState.comboCount)))
        .takeIf { tableState.comboCount > 0 }
}

/** 圈風與局數行。 */
internal const val HONG_KONG_ROUND_TITLE_LINE: String = "mahjongcraft:hongkong/round_title"

/** 連莊次數行。 */
internal const val HONG_KONG_DEALER_STREAK_LINE: String = "mahjongcraft:hongkong/dealer_streak"

/** 桌面局況面板的圈風行。 */
internal const val HONG_KONG_TABLE_WIND_LINE: String = "mahjongcraft:hongkong/table_wind"

/** 桌面局況面板的局數行。 */
internal const val HONG_KONG_TABLE_HAND_LINE: String = "mahjongcraft:hongkong/table_hand"

/** 上牌在操作卡中的順序，與其他規則的吃牌相同。 */
private const val CHOW_ACTION_ORDER: Int = 0

/** 食糊在操作卡中的順序，與其他規則的榮和相同。 */
private const val WIN_ACTION_ORDER: Int = 3

/** 公開花牌在操作卡中的順序。 */
private const val REVEAL_FLOWER_ACTION_ORDER: Int = 8
