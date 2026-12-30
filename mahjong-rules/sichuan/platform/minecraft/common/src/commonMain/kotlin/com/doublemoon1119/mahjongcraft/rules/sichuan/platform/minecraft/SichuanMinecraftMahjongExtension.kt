package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlRuleDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlDisplayOrders
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.DecisionStatusDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.RuleDecisionDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileAreaDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AutomaticControlDisplayRegistrar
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleCatalogueRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleDecisionDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TableTileLayoutProfileRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinCelebrationShowcaseRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabels
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabelsDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementRuleTemplateBindingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableAddedKanPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.standardAssetKey
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement.SichuanAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue.SichuanCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys

/** 四川麻將在 Minecraft 的呈現：設定畫面、開局選擇與定缺標示、局況、已和的牌、結算番種、圖鑑與進度。 */
object SichuanMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("sichuan")

    /** 對局數據中和牌使用的文字。 */
    override fun registerPlayerStatisticsItemDisplays(registry: PlayerStatisticsItemDisplayRegistrar) {
        registry.registerBadges(StatisticsBadgeDisplayDefinition(ruleModuleId = SichuanRuleModuleIds.SICHUAN, rootAdvancementId = "mahjongcraft:sichuan/root"))
        registry.registerWin(
            definition = StatisticsWinDisplayDefinition(
                ruleModuleId = SichuanRuleModuleIds.SICHUAN,
                patternsNameKey = SichuanTranslationKeys.STATISTICS_PATTERNS,
                sizeText = { quantities -> quantities[SichuanWinSettlementIds.FAN_TOTAL_FIELD]?.let(SichuanWinSettlementDetailTexts.fanTotalText::quantities) },
            ),
        )
    }

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        registry.register(MinecraftRuleTileAppearanceDefinition(SichuanRuleModuleIds.SICHUAN, BuiltInMinecraftTileAppearanceIds.DEFAULT))
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(SichuanRuleModuleIds.SICHUAN, SichuanTranslationKeys.RULE_NAME))
    }

    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        // 四川麻將把和別人打出的牌說成「胡牌」，不是「榮和」。
        registry.register(
            definition = GameActionVocabularyDefinition(
                ruleModuleId = SichuanRuleModuleIds.SICHUAN,
                actionId = BuiltInGameActionIds.RON,
                vocabulary = GameActionVocabulary(labelKey = SichuanTranslationKeys.ACTION_HU, messageKey = SichuanTranslationKeys.ACTION_HU_MESSAGE, order = HU_ACTION_ORDER),
            ),
        )
    }

    /** 四川麻將沒有吃，「不吃碰槓」改叫「不碰槓」。排列順序沿用預設。 */
    override fun registerAutomaticControlDisplays(registry: AutomaticControlDisplayRegistrar) {
        registry.register(
            definition = AutomaticControlRuleDisplayDefinition(
                ruleModuleId = SichuanRuleModuleIds.SICHUAN,
                controlId = BuiltInAutomaticControlIds.DECLINE_CALLS,
                display = AutomaticControlDisplay(
                    labelTranslationKey = SichuanTranslationKeys.AUTOMATIC_CONTROL_DECLINE_CALLS,
                    descriptionTranslationKey = SichuanTranslationKeys.AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.DECLINE_CALLS,
                ),
            ),
        )
    }

    override fun registerRuleDecisionDisplayNames(registry: RuleDecisionDisplayNameRegistrar) {
        registry.register(
            definition = RuleDecisionDisplayNameDefinition(
                id = SichuanRuleDecisionResolver.EXCHANGE_STEP,
                translationKey = SichuanTranslationKeys.DECISION_EXCHANGE_THREE,
                descriptionTranslationKey = SichuanTranslationKeys.DECISION_EXCHANGE_THREE_DESCRIPTION,
            ),
        )
        registry.register(
            definition = RuleDecisionDisplayNameDefinition(
                id = SichuanRuleDecisionResolver.VOID_SUIT_STEP,
                translationKey = SichuanTranslationKeys.DECISION_VOID_SUIT,
                descriptionTranslationKey = SichuanTranslationKeys.DECISION_VOID_SUIT_DESCRIPTION,
            ),
        )
        // 和牌後的整理沒有玩家操作，牌譜只會出現開始與完成兩筆，完成那一筆直接寫成「和牌後繼續本局」。
        registry.register(
            definition = RuleDecisionDisplayNameDefinition(
                id = SichuanRuleDecisionResolver.AFTER_WIN_STEP,
                translationKey = SichuanTranslationKeys.DECISION_AFTER_WIN,
                historyCompletedTranslationKey = SichuanTranslationKeys.DECISION_AFTER_WIN_COMPLETED,
            ),
        )
        VOID_SUIT_KEYS.forEach { (suit, translationKey) ->
            registry.register(RuleDecisionDisplayNameDefinition(SichuanPublicIndicatorIds.voidSuitOption(suit), translationKey, previewTileRange = suitTileRange(suit)))
        }
    }

    override fun registerPublicPlayerIndicatorDisplays(registry: PublicPlayerIndicatorDisplayRegistrar) {
        Tile.Suit.entries.forEach { suit ->
            registry.register(
                definition = PublicPlayerIndicatorDisplayDefinition(
                    id = SichuanPublicIndicatorIds.voidSuitOption(suit),
                    display = PublicPlayerIndicatorDisplay(SichuanTranslationKeys.VOID_SUIT_INDICATOR, tileRange = suitTileRange(suit)),
                ),
            )
        }
        listOf(
            SichuanSettlementIds.FLOWER_PIG to SichuanTranslationKeys.SETTLEMENT_FLOWER_PIG,
            SichuanSettlementIds.FLOWER_PIG_CHECK to SichuanTranslationKeys.SETTLEMENT_FLOWER_PIG_CHECK,
            SichuanSettlementIds.NOT_READY_CHECK to SichuanTranslationKeys.SETTLEMENT_NOT_READY_CHECK,
            SichuanSettlementIds.KAN_REFUND to SichuanTranslationKeys.SETTLEMENT_KAN_REFUND,
            SichuanSettlementIds.KAN_TRANSFER to SichuanTranslationKeys.SETTLEMENT_KAN_TRANSFER,
            SichuanSettlementIds.KAN_WIND to SichuanTranslationKeys.SETTLEMENT_KAN_WIND,
            SichuanSettlementIds.KAN_RAIN to SichuanTranslationKeys.SETTLEMENT_KAN_RAIN,
        ).forEach { (id, translationKey) ->
            registry.register(PublicPlayerIndicatorDisplayDefinition(id, PublicPlayerIndicatorDisplay(translationKey, colorRgb = SETTLEMENT_TEXT_COLOR)))
        }
    }

    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(SICHUAN_ROUND_TITLE_LINE, RoundInfoLineDisplay(SichuanTranslationKeys.ROUND_INFO_TITLE)))
        registry.register(RoundInfoLineProviderDefinition(SichuanRuleModuleIds.SICHUAN, RoundInfoLineProvider(::sichuanRoundInfoLines)))
    }

    override fun registerHistoryTileSetAsideDisplays(registry: HistoryTileSetAsideDisplayRegistrar) {
        registry.register(HistoryTileAreaDisplayDefinition(SichuanPlayerTileAreaIds.WON_TILES, SichuanTranslationKeys.HISTORY_TILE_AREA_WON_TILES))
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(SichuanExhaustiveDrawReason.Normal.id, BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL))
        registry.register(
            definition = ExhaustiveDrawSettlementStatusLabelsDefinition(
                reasonId = SichuanExhaustiveDrawReason.Normal.id,
                labels = ExhaustiveDrawSettlementStatusLabels(
                    beneficiaryTranslationKey = SichuanTranslationKeys.SETTLEMENT_READY,
                    othersTranslationKey = SichuanTranslationKeys.SETTLEMENT_NOT_READY,
                ),
            ),
        )
    }

    override fun registerWinCelebrationShowcases(registry: WinCelebrationShowcaseRegistrar) {
        sichuanWinCelebrationShowcases().forEach(registry::register)
    }

    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(SichuanWinSettlementTemplates.TEMPLATE)
        registry.register(WinSettlementRuleTemplateBindingDefinition(SichuanRuleModuleIds.SICHUAN, SichuanWinSettlementTemplates.TEMPLATE_KEY))
        SichuanWinSettlementTemplates.EXTENSION_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> snapshot.extensionField(fieldId) })
        }
        registry.register(WinSettlementDetailTextFormatterDefinition(SichuanWinSettlementIds.FAN_FIELD, SichuanWinSettlementDetailTexts.fanText))
        registry.register(WinSettlementDetailTextFormatterDefinition(SichuanWinSettlementIds.FAN_TOTAL_FIELD, SichuanWinSettlementDetailTexts.fanTotalText))
    }

    /** 聽牌提示中四川麻將的和牌資格與放過和牌狀態。 */
    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        listOf(
            SichuanDiscardReadinessAnalyzer.StatusIds.PASSED_WIN to SichuanTranslationKeys.HUD_PASSED_WIN,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to SichuanTranslationKeys.HUD_WIN_TSUMO_ONLY,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to SichuanTranslationKeys.HUD_WIN_BELOW_MINIMUM,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_NOT_AVAILABLE to SichuanTranslationKeys.HUD_WIN_NOT_AVAILABLE,
        ).forEach { (statusId, translationKey) ->
            registry.register(DecisionStatusDisplayNameDefinition(SichuanRuleModuleIds.SICHUAN, statusId, translationKey))
        }
    }

    /** 登記四川麻將碰、槓、胡牌與自摸的宣告語音。四川麻將不能吃牌，也沒有宣告聽牌。 */
    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        listOf(
            BuiltInGameActionSoundIds.PON to SichuanGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to SichuanGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to SichuanGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to SichuanGameActionVoiceSoundIds.TSUMO,
        ).forEach { (actionId, soundId) ->
            registry.register(GameActionSoundDefinition(SichuanRuleModuleIds.SICHUAN, actionId, GameActionSoundPresentation(soundId)))
        }
    }

    /** 依正式結算的番種判定四川麻將專屬進度。 */
    override fun registerGameAchievementResolvers(registry: GameAchievementResolverRegistrar) {
        registry.register(SichuanAchievementResolver())
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(sichuanGameConfigPresentation())
    }

    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(SichuanCatalogueProvider())
    }

    override fun registerTableTileLayoutProfiles(registry: TableTileLayoutProfileRegistrar) {
        registry.register(
            definition = TableTileLayoutProfileDefinition(
                ruleModuleId = SichuanRuleModuleIds.SICHUAN,
                profile = SICHUAN_TABLE_TILE_LAYOUT,
                setAsideTileLimit = WON_TILE_LIMIT,
                passingAreaIds = setOf(SichuanPlayerTileAreaIds.EXCHANGE),
            ),
        )
    }
}

/**
 * 四川麻將的局況：第幾局與牌牆剩餘張數。
 *
 * @param tableState 目前的權威桌況。
 * @return 依顯示順序排列的局況行。
 */
internal fun sichuanRoundInfoLines(tableState: TableState): List<RoundInfoLine> = listOf(
    RoundInfoLine(SICHUAN_ROUND_TITLE_LINE, listOf(RoundInfoArgument.Number(tableState.roundSerial + 1))),
    RoundInfoLine(BuiltInRoundInfoLineKeys.WALL_REMAINING, listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount))),
)

/** 局數行。 */
internal const val SICHUAN_ROUND_TITLE_LINE: String = "mahjongcraft:sichuan/round_title"

/** 每種花色的定缺選項文字。 */
private val VOID_SUIT_KEYS: Map<Tile.Suit, String> = mapOf(
    Tile.Suit.Character to SichuanTranslationKeys.VOID_SUIT_CHARACTER,
    Tile.Suit.Dot to SichuanTranslationKeys.VOID_SUIT_DOT,
    Tile.Suit.Bamboo to SichuanTranslationKeys.VOID_SUIT_BAMBOO,
)

/**
 * 一門花色從一到九的牌面，代表定缺的那一門。
 *
 * @param suit 花色。
 * @return 一到九的牌面範圍。
 */
private fun suitTileRange(suit: Tile.Suit): TileFaceRange = TileFaceRange(Tile.Numeric(suit, MIN_NUMBER).standardAssetKey(), Tile.Numeric(suit, MAX_NUMBER).standardAssetKey())

/** 數牌最小的點數。 */
private const val MIN_NUMBER: Int = 1

/** 數牌最大的點數。 */
private const val MAX_NUMBER: Int = 9

/**
 * 四川麻將的桌面牌位：副露全部直立、加槓四張一列，其他沿用標準擺法。
 *
 * 四川麻將沒有吃，碰與槓不用把牌橫放標示來源。
 */
private val SICHUAN_TABLE_TILE_LAYOUT = TableTileLayoutProfile(
    claimedTileSideways = false,
    addedKan = TableAddedKanPlacement.IN_ROW,
)

/**
 * 一位玩家一局最多擺到面前的已和的牌數。
 *
 * 血流成河每次自摸都把和的牌擺到面前。開局後牌牆剩 55 張，四人輪流摸，一位玩家最多摸到 14 張。
 */
private const val WON_TILE_LIMIT: Int = 14

/** 胡牌在操作卡中的順序，與其他規則的榮和相同。 */
private const val HU_ACTION_ORDER: Int = 3

/** 牌牆摸完時規則自訂的結算狀態與收付原因的文字顏色。 */
private const val SETTLEMENT_TEXT_COLOR: Int = 0xFFB05C
