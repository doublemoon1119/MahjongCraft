package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlRuleDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlDisplayOrders
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryDiscardMarkerDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryDiscardMarkerDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.history.v0.HistoryTileAreaDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PublicPlayerIndicatorIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AutomaticControlDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.DecisionStatusDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameAchievementResolverRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionVocabularyRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HistoryDiscardMarkerDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HistoryTileSetAsideDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.HudPreviewScenarioRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerStatisticsItemDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PublicPlayerIndicatorDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundOutcomeDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleCatalogueRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleWordingRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TablePropDescriberRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TableTileLayoutProfileRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileEmojiRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileLabelRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinCelebrationShowcaseRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.WinSettlementPresentationTemplateRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInWinSettlementTextKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabels
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabelsDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.RoundOutcomeDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementPresentationFieldProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsBadgeDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsWinDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInTablePropKinds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.BuiltInRuleWordingIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.RuleWordingDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileStyleAssetDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfileDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileEmojiDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileLabelDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileStyleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.blackTextOnRedTile
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiHistoryDiscardMarkerIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPaymentReasonIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.achievement.RiichiGameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.catalogue.RiichiCatalogueProvider
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys

/**
 * 日麻（四人與三人）的 Minecraft 呈現整合，與平台無關的日麻 extension 使用同一個 extension ID。
 *
 * 包含赤五的貼圖、名稱、表情與標籤、規則名稱與設定畫面、規則說明、成就、役滿演出、流局原因名稱、
 * 胡牌結算版面、動作用語、決策狀態、音效、資訊列、桌面物件說明、立直標示，以及歷史畫面的流局滿貫名稱與立直宣告牌。
 * 綁定到規則模組 ID 的項目透過 [RiichiFamilyMinecraftPresentation] 登記，四人與三人日麻各登記一次。
 */
object RiichiMinecraftMahjongExtension : MinecraftMahjongExtension {
    override val id: String = MahjongCraftMetadata.id("riichi")

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerTileAppearance(registry, ruleModuleId) }
        registry.register(
            definition = MinecraftTileStyleAssetDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Character, 5),
                assetKey = "m5_red",
            ),
        )
        registry.register(
            definition = MinecraftTileStyleAssetDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Dot, 5),
                assetKey = "p5_red",
            ),
        )
        registry.register(
            definition = MinecraftTileStyleAssetDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Bamboo, 5),
                assetKey = "s5_red",
            ),
        )
    }

    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(
            definition = TileStyleDisplayNameDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Character, 5),
                translationKey = RiichiTranslationKeys.TILE_RED_FIVE_CHARACTER,
            ),
        )
        registry.register(
            definition = TileStyleDisplayNameDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Dot, 5),
                translationKey = RiichiTranslationKeys.TILE_RED_FIVE_DOT,
            ),
        )
        registry.register(
            definition = TileStyleDisplayNameDefinition(
                styleId = RiichiTileValues.RED_FIVE_APPEARANCE_ID,
                tile = Tile.Numeric(Tile.Suit.Bamboo, 5),
                translationKey = RiichiTranslationKeys.TILE_RED_FIVE_BAMBOO,
            ),
        )
    }

    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(RiichiRuleModuleIds.RIICHI, RiichiTranslationKeys.RULE_NAME))
        registry.register(RuleModuleDisplayNameDefinition(RiichiRuleModuleIds.THREE_PLAYER, RiichiTranslationKeys.RULE_NAME_THREE_PLAYER))
    }

    override fun registerTileEmojis(registry: TileEmojiRegistrar) {
        registry.register(TileEmojiDefinition("m5_red", "🀬"))
        registry.register(TileEmojiDefinition("s5_red", "🀭"))
        registry.register(TileEmojiDefinition("p5_red", "🀮"))
    }

    /** 赤五牌面印刷成紅色，角落文字用黑色。 */
    override fun registerTileLabels(registry: TileLabelRegistrar) {
        registry.register(TileLabelDefinition("m5_red", blackTextOnRedTile("5")))
        registry.register(TileLabelDefinition("s5_red", blackTextOnRedTile("5")))
        registry.register(TileLabelDefinition("p5_red", blackTextOnRedTile("5")))
    }

    override fun registerRuleCatalogues(registry: RuleCatalogueRegistrar) {
        registry.register(RiichiCatalogueProvider())
        registry.register(
            provider = RiichiCatalogueProvider(
                ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
                configClass = ThreePlayerRiichiRuleConfig::class,
                defaultConfig = ::ThreePlayerRiichiRuleConfig,
            ),
        )
    }

    override fun registerGameAchievementResolvers(registry: GameAchievementResolverRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> registry.register(RiichiGameAchievementResolver(ruleModuleId)) }
    }

    override fun registerWinCelebrationShowcases(registry: WinCelebrationShowcaseRegistrar) {
        riichiWinCelebrationShowcases().forEach(registry::register)
    }

    override fun registerHudPreviewScenarios(registry: HudPreviewScenarioRegistrar) {
        riichiHudPreviewScenarios().forEach(registry::register)
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.Normal.id, BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.KyuushuKyuuhai.id, RiichiTranslationKeys.ACTION_KYUUSHU_KYUUHAI))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.SuufonRenda.id, RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUFON_RENDA))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.SuukanNagare.id, RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUKAN_NAGARE))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.SuuchaRiichi.id, RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUCHA_RIICHI))
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(RiichiExhaustiveDrawReason.SanchaHou.id, RiichiTranslationKeys.EXHAUSTIVE_DRAW_SANCHA_HOU))
        registry.register(
            definition = ExhaustiveDrawReasonDisplayNameDefinition(
                reasonId = RiichiExhaustiveDrawReason.DoubleRonAbort.id,
                translationKey = RiichiTranslationKeys.EXHAUSTIVE_DRAW_DOUBLE_RON_ABORT,
            ),
        )
        registry.register(
            definition = ExhaustiveDrawSettlementStatusLabelsDefinition(
                reasonId = RiichiExhaustiveDrawReason.Normal.id,
                labels = ExhaustiveDrawSettlementStatusLabels(
                    beneficiaryTranslationKey = RiichiTranslationKeys.EXHAUSTIVE_DRAW_TENPAI,
                    othersTranslationKey = RiichiTranslationKeys.EXHAUSTIVE_DRAW_NOTEN,
                ),
            ),
        )
    }

    override fun registerRoundOutcomeDisplayNames(registry: RoundOutcomeDisplayNameRegistrar) {
        registry.register(RoundOutcomeDisplayNameDefinition(RiichiRoundOutcomeIds.NAGASHI_MANGAN, RiichiTranslationKeys.OUTCOME_NAGASHI_MANGAN))
        registry.register(RoundOutcomeDisplayNameDefinition(RiichiMatchEndReasonIds.DEALER_TOP_FINISH, RiichiTranslationKeys.OUTCOME_DEALER_TOP_FINISH))
    }

    /** 三人日麻拔出的北在牌譜上標示為「拔出的牌」。 */
    override fun registerHistoryTileSetAsideDisplays(registry: HistoryTileSetAsideDisplayRegistrar) {
        registry.register(HistoryTileAreaDisplayDefinition(RiichiPlayerTileAreaIds.NORTH, RiichiTranslationKeys.HISTORY_TILE_AREA_NORTH))
    }

    /** 立直宣告的牌在歷史牌河上橫擺，提示顯示「立直」。 */
    override fun registerHistoryDiscardMarkerDisplays(registry: HistoryDiscardMarkerDisplayRegistrar) {
        registry.register(
            definition = HistoryDiscardMarkerDisplayDefinition(
                markerId = RiichiHistoryDiscardMarkerIds.RIICHI_DECLARED,
                display = HistoryDiscardMarkerDisplay(labelTranslationKey = RiichiTranslationKeys.INDICATOR_RIICHI, sideways = true),
            ),
        )
    }

    /** 日麻完整模板綁定日麻規則。標題與胡牌者摘要涵蓋流局滿貫，役種、翻符與役滿倍數直接顯示規則提供的內容，寶牌與裏寶牌指示牌固定顯示五個位置。 */
    override fun registerWinSettlementPresentationTemplates(registry: WinSettlementPresentationTemplateRegistrar) {
        registry.register(RiichiWinSettlementTemplates.RIICHI)
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerWinSettlementTemplate(registry, ruleModuleId) }
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(RiichiWinSettlementTemplates.OUTCOME_TITLE) { snapshot ->
                PresentationValue.TextValue(
                    translationKey = when {
                        snapshot.outcomeId == RiichiRoundOutcomeIds.NAGASHI_MANGAN -> RiichiTranslationKeys.SETTLEMENT_NAGASHI_MANGAN
                        else -> snapshot.winActionLabelKey
                    },
                )
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(RiichiWinSettlementTemplates.WINNER_SUMMARY) { snapshot ->
                if (snapshot.isTsumo || snapshot.outcomeId == RiichiRoundOutcomeIds.NAGASHI_MANGAN) {
                    PresentationValue.TextValue("%s", listOf(snapshot.winnerDisplayName))
                } else {
                    PresentationValue.TextValue(
                        translationKey = BuiltInWinSettlementTextKeys.RON_RELATIONSHIP,
                        arguments = listOf(snapshot.winnerDisplayName, snapshot.responsiblePlayerDisplayName.orEmpty()),
                    )
                }
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(RiichiWinSettlementTemplates.DORA_LABEL) {
                PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_DORA)
            },
        )
        registry.register(
            definition = WinSettlementPresentationFieldProviderDefinition(RiichiWinSettlementTemplates.URA_DORA_LABEL) {
                PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_URA_DORA)
            },
        )
        registry.register(WinSettlementDetailTextFormatterDefinition(RiichiWinSettlementIds.YAKU_FIELD, RiichiWinSettlementDetailTexts.yaku))
        registry.register(WinSettlementDetailTextFormatterDefinition(RiichiWinSettlementIds.HAN_FU_FIELD, RiichiWinSettlementDetailTexts.hanFu))
        registry.register(WinSettlementDetailTextFormatterDefinition(RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD, RiichiWinSettlementDetailTexts.yakumanTotal))
        RiichiWinSettlementTemplates.ENTRY_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> snapshot.extensionField(fieldId) })
        }
        RiichiWinSettlementTemplates.INDICATOR_FIELDS.forEach { fieldId ->
            registry.register(WinSettlementPresentationFieldProviderDefinition(fieldId) { snapshot -> RiichiWinSettlementTemplates.indicatorTiles(snapshot, fieldId) })
        }
    }

    override fun registerPlayerStatisticsItemDisplays(registry: PlayerStatisticsItemDisplayRegistrar) {
        registry.register(PlayerStatisticsItemDisplayDefinition(RiichiStatisticsItems.RIICHI_RATE, PlayerStatisticsItemDisplay(RiichiTranslationKeys.STATISTICS_RIICHI_RATE, RiichiTranslationKeys.STATISTICS_RIICHI_RATE_TOOLTIP)))
        registry.register(PlayerStatisticsItemDisplayDefinition(RiichiStatisticsItems.WIN_POINTS, PlayerStatisticsItemDisplay(RiichiTranslationKeys.STATISTICS_WIN_POINTS, RiichiTranslationKeys.STATISTICS_WIN_POINTS_TOOLTIP, fractionDigits = 0)))
        registry.register(PlayerStatisticsItemDisplayDefinition(RiichiStatisticsItems.BUSTED_RATE, PlayerStatisticsItemDisplay(RiichiTranslationKeys.STATISTICS_BUSTED_RATE, RiichiTranslationKeys.STATISTICS_BUSTED_RATE_TOOLTIP)))
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.registerBadges(StatisticsBadgeDisplayDefinition(ruleModuleId = ruleModuleId, rootAdvancementId = "mahjongcraft:riichi/root"))
            registry.registerWin(
                definition = StatisticsWinDisplayDefinition(
                    ruleModuleId = ruleModuleId,
                    patternsNameKey = RiichiTranslationKeys.STATISTICS_PATTERNS,
                    amountEntryIds = RiichiStatisticsItems.DORA_ENTRIES,
                    sizeText = RiichiWinSettlementDetailTexts::sizeText,
                ),
            )
        }
    }

    override fun registerPublicPlayerIndicatorDisplays(registry: PublicPlayerIndicatorDisplayRegistrar) {
        // 標記前面畫與桌上那支點棒相同外觀的點棒圖示。
        val thousandStick = PublicPlayerIndicatorIcon(BuiltInTablePropKinds.SCORING_STICK, TablePropContent.CustomVariant(RiichiTableProps.STICK_POT_VARIANT))
        val hundredStick = PublicPlayerIndicatorIcon(BuiltInTablePropKinds.SCORING_STICK, TablePropContent.CustomVariant(RiichiTableProps.COMBO_STICK_VARIANT))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPublicIndicatorIds.RIICHI, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.INDICATOR_RIICHI, icon = thousandStick)))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPublicIndicatorIds.HONBA, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.INDICATOR_HONBA, icon = hundredStick)))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPaymentReasonIds.RIICHI_STICK, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.PAYMENT_RIICHI_STICK)))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPaymentReasonIds.DEAL_IN, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.PAYMENT_DEAL_IN)))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPaymentReasonIds.DEPOSITS, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.PAYMENT_DEPOSITS)))
        registry.register(PublicPlayerIndicatorDisplayDefinition(RiichiPaymentReasonIds.HONBA, PublicPlayerIndicatorDisplay(RiichiTranslationKeys.PAYMENT_HONBA)))
        registry.register(
            definition = PublicPlayerIndicatorDisplayDefinition(
                id = RiichiPublicIndicatorIds.CARRIED_DEPOSITS,
                display = PublicPlayerIndicatorDisplay(RiichiTranslationKeys.INDICATOR_CARRIED_DEPOSITS, icon = thousandStick),
            ),
        )
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(riichiGameConfigPresentation())
        registry.register(threePlayerRiichiGameConfigPresentation())
    }

    /** 宣告語音依動作 ID 對應。三人日麻沿用同一組，另有拔北語音。 */
    override fun registerGameActionSounds(registry: GameActionSoundPresentationRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerGameActionSounds(registry, ruleModuleId) }
        registry.register(
            definition = GameActionSoundDefinition(
                ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
                actionId = RiichiGameAction.PullNorth.id,
                presentation = GameActionSoundPresentation(RiichiGameActionVoiceSoundIds.PULL_NORTH),
            ),
        )
    }

    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) {
        registry.register(RoundInfoLineDisplayDefinition(RIICHI_TITLE_KEY, RoundInfoLineDisplay(RiichiTranslationKeys.ROUND_INFO_TITLE)))
        registry.register(RoundInfoLineDisplayDefinition(RIICHI_WALL_REMAINING_KEY, RoundInfoLineDisplay(RiichiTranslationKeys.ROUND_INFO_WALL_REMAINING)))
        registry.register(RoundInfoLineDisplayDefinition(RIICHI_STICK_POT_KEY, RoundInfoLineDisplay(RiichiTranslationKeys.ROUND_INFO_STICK_POT)))
        registry.register(RoundInfoLineDisplayDefinition(RIICHI_TABLE_ROUND_KEY, RoundInfoLineDisplay(RiichiTranslationKeys.ROUND_INFO_TABLE_ROUND)))
        registry.register(RoundInfoLineDisplayDefinition(RIICHI_TABLE_REPEAT_KEY, RoundInfoLineDisplay(RiichiTranslationKeys.ROUND_INFO_TABLE_REPEAT)))
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerRoundInfo(registry, ruleModuleId) }
    }

    /** 日麻把牌堆稱為牌山、槓的英文為 Kan。 */
    override fun registerRuleWordings(registry: RuleWordingRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(RuleWordingDefinition(ruleModuleId, BuiltInRuleWordingIds.WALL_EXHAUSTED, RiichiTranslationKeys.WALL_EXHAUSTED))
            registry.register(RuleWordingDefinition(ruleModuleId, BuiltInRuleWordingIds.HISTORY_KAN, RiichiTranslationKeys.HISTORY_ACTION_KAN))
        }
    }

    /**
     * 覆寫自動操作的名稱，排列順序沿用預設。
     *
     * - 日麻把「打出剛摸到的牌」稱為摸切，說明沿用預設。
     * - 三人日麻沒有吃，「不吃碰槓」改叫「不碰槓」。
     */
    override fun registerAutomaticControlDisplays(registry: AutomaticControlDisplayRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId ->
            registry.register(
                definition = AutomaticControlRuleDisplayDefinition(
                    ruleModuleId = ruleModuleId,
                    controlId = BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
                    display = AutomaticControlDisplay(
                        labelTranslationKey = RiichiTranslationKeys.AUTOMATIC_CONTROL_TSUMOGIRI,
                        descriptionTranslationKey = BuiltInAutomaticControlTranslationKeys.AUTO_TSUMOGIRI_DESCRIPTION,
                        displayOrder = BuiltInAutomaticControlDisplayOrders.AUTO_TSUMOGIRI,
                    ),
                ),
            )
        }
        registry.register(
            definition = AutomaticControlRuleDisplayDefinition(
                ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
                controlId = BuiltInAutomaticControlIds.DECLINE_CALLS,
                display = AutomaticControlDisplay(
                    labelTranslationKey = RiichiTranslationKeys.THREE_PLAYER_AUTOMATIC_CONTROL_DECLINE_CALLS,
                    descriptionTranslationKey = RiichiTranslationKeys.THREE_PLAYER_AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION,
                    displayOrder = BuiltInAutomaticControlDisplayOrders.DECLINE_CALLS,
                ),
            ),
        )
    }

    /** 立直與九種九牌接在核心動作（自摸為 4）之後。三人日麻另有拔北。 */
    override fun registerGameActionVocabulary(registry: GameActionVocabularyRegistrar) {
        RiichiFamilyMinecraftPresentation.registerGameActionVocabulary(registry, RiichiRuleModuleIds.RIICHI, includesPullNorth = false)
        RiichiFamilyMinecraftPresentation.registerGameActionVocabulary(registry, RiichiRuleModuleIds.THREE_PLAYER, includesPullNorth = true)
    }

    override fun registerDecisionStatusDisplayNames(registry: DecisionStatusDisplayNameRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerDecisionStatusDisplayNames(registry, ruleModuleId) }
    }

    override fun registerTablePropDescribers(registry: TablePropDescriberRegistrar) {
        RIICHI_FAMILY_RULE_MODULE_IDS.forEach { ruleModuleId -> RiichiFamilyMinecraftPresentation.registerTableProps(registry, ruleModuleId) }
    }

    override fun registerTableTileLayoutProfiles(registry: TableTileLayoutProfileRegistrar) {
        registry.register(TableTileLayoutProfileDefinition(RiichiRuleModuleIds.RIICHI, TableTileLayoutProfile.STANDARD))
        // 三人日麻拔出的北擺在副露後面，一副牌只有四張北。
        registry.register(
            definition = TableTileLayoutProfileDefinition(
                ruleModuleId = RiichiRuleModuleIds.THREE_PLAYER,
                profile = TableTileLayoutProfile(wallInset = THREE_PLAYER_WALL_INSET),
                setAsideTileLimit = NORTH_TILE_COUNT,
            ),
        )
    }
}

/** 一副牌的北張數，也就是三人日麻一位玩家最多拔出的北。 */
private const val NORTH_TILE_COUNT: Int = 4

/**
 * 三人日麻牌牆往桌心移動的距離（單位：方塊）。副露、北與手牌排成一列放不下時，北改排在副露前面的第二列，
 * 牌牆要讓出這一列的空間。
 */
private const val THREE_PLAYER_WALL_INSET: Double = 0.04

/** 共用日麻呈現登記的規則模組：四人與三人日麻。 */
private val RIICHI_FAMILY_RULE_MODULE_IDS: List<String> = listOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER)
