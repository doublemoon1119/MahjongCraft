package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabels
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.standardAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanGameConfigTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證四川麻將在 Minecraft 登記的開局選擇名稱、結算番種文字與設定畫面的玩法。 */
class SichuanMinecraftMahjongExtensionTest {
    /** 聽牌提示的每個四川麻將狀態都有名稱。 */
    @Test
    fun `every readiness status has a name`() {
        val registry = DecisionStatusDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerDecisionStatusDisplayNames(this) }

        listOf(
            SichuanDiscardReadinessAnalyzer.StatusIds.PASSED_WIN to SichuanTranslationKeys.HUD_PASSED_WIN,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to SichuanTranslationKeys.HUD_WIN_TSUMO_ONLY,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to SichuanTranslationKeys.HUD_WIN_BELOW_MINIMUM,
            SichuanDiscardReadinessAnalyzer.StatusIds.WIN_NOT_AVAILABLE to SichuanTranslationKeys.HUD_WIN_NOT_AVAILABLE,
        ).forEach { (statusId, key) -> assertEquals(expected = key, actual = registry.find(SichuanRuleModuleIds.SICHUAN, statusId)) }
    }

    /** 碰、槓、胡牌與自摸各有一段宣告語音；四川麻將不能吃牌，也沒有宣告聽牌，所以只有這四段。 */
    @Test
    fun `pon, kan, ron and tsumo have a voice`() {
        val definitions = mutableListOf<GameActionSoundDefinition>()
        SichuanMinecraftMahjongExtension.registerGameActionSounds(
            registry = object : GameActionSoundPresentationRegistrar {
                override val registrationKeys: Set<String> get() = emptySet()
                override val isFrozen: Boolean get() = false

                override fun register(definition: GameActionSoundDefinition) {
                    definitions += definition
                }
            },
        )

        val expected = mapOf(
            BuiltInGameActionSoundIds.PON to SichuanGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to SichuanGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to SichuanGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to SichuanGameActionVoiceSoundIds.TSUMO,
        )
        assertEquals(expected, definitions.associate { it.actionId to it.presentation.soundId })
        assertTrue(definitions.all { it.ruleModuleId == SichuanRuleModuleIds.SICHUAN })
    }

    /** 換三張、定缺兩個步驟都有名稱與說明，三種定缺花色都有名稱。 */
    @Test
    fun `every opening step and void suit option has a name`() {
        val registry = RuleDecisionDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerRuleDecisionDisplayNames(this) }

        assertEquals(expected = SichuanTranslationKeys.DECISION_EXCHANGE_THREE, actual = registry.find(SichuanRuleDecisionResolver.EXCHANGE_STEP))
        assertEquals(expected = SichuanTranslationKeys.DECISION_VOID_SUIT, actual = registry.find(SichuanRuleDecisionResolver.VOID_SUIT_STEP))
        assertEquals(expected = SichuanTranslationKeys.DECISION_EXCHANGE_THREE_DESCRIPTION, actual = registry.findDescription(SichuanRuleDecisionResolver.EXCHANGE_STEP))
        assertEquals(expected = SichuanTranslationKeys.DECISION_VOID_SUIT_DESCRIPTION, actual = registry.findDescription(SichuanRuleDecisionResolver.VOID_SUIT_STEP))
        Tile.Suit.entries.forEach { suit -> assertTrue(registry.find(SichuanPublicIndicatorIds.voidSuitOption(suit)) != null, "Missing void suit name: $suit") }
    }

    /** 和牌後的整理步驟有名稱，牌譜中完成那一筆直接寫成「和牌後繼續本局」。 */
    @Test
    fun `the after-win step names its history completion`() {
        val registry = RuleDecisionDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerRuleDecisionDisplayNames(this) }

        assertEquals(expected = SichuanTranslationKeys.DECISION_AFTER_WIN, actual = registry.find(SichuanRuleDecisionResolver.AFTER_WIN_STEP))
        assertEquals(
            expected = SichuanTranslationKeys.DECISION_AFTER_WIN_COMPLETED,
            actual = registry.findHistoryCompleted(SichuanRuleDecisionResolver.AFTER_WIN_STEP),
        )
    }

    /** 定缺選項卡片與座位上的定缺標記都畫出那一門的一到九。 */
    @Test
    fun `void suit options and indicators show the suit from one to nine`() {
        val names = RuleDecisionDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerRuleDecisionDisplayNames(this) }
        val indicators = PublicPlayerIndicatorDisplayRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerPublicPlayerIndicatorDisplays(this) }

        Tile.Suit.entries.forEach { suit ->
            val optionId = SichuanPublicIndicatorIds.voidSuitOption(suit)
            val expected = TileFaceRange(Tile.Numeric(suit, 1).standardAssetKey(), Tile.Numeric(suit, 9).standardAssetKey())
            assertEquals(expected = expected, actual = names.findPreviewTileRange(optionId))
            val display = assertNotNull(indicators.find(optionId))
            assertEquals(expected = SichuanTranslationKeys.VOID_SUIT_INDICATOR, actual = display.translationKey)
            assertEquals(expected = expected, actual = display.tileRange)
        }
    }

    /** 番種條目寫出番種名稱與番數；天胡沒有番數，改寫封頂並強調。 */
    @Test
    fun `fan entries show their name and fan or the cap`() {
        val entries = SichuanWinSettlementDetailTexts.fanText.entries(
            entries = listOf(
                WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.FULL_FLUSH), WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, 2)),
                WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.HEAVENLY_WIN)),
            ),
        ).entries

        assertEquals(
            expected = listOf(
                PresentationValue.EntryListValue.Entry(
                    translationKey = SichuanFanTranslationKeys.keyFor(SichuanFanType.FULL_FLUSH),
                    trailingTranslationKey = SichuanTranslationKeys.SETTLEMENT_FAN_COUNT,
                    trailingTranslationArgument = "2",
                ),
                PresentationValue.EntryListValue.Entry(
                    translationKey = SichuanFanTranslationKeys.keyFor(SichuanFanType.HEAVENLY_WIN),
                    trailingTranslationKey = SichuanTranslationKeys.SETTLEMENT_FAN_CAP,
                    emphasis = EntryEmphasis.HIGHLIGHTED,
                ),
            ),
            actual = entries,
        )
    }

    /** 每個番種的結算條目都對應到名稱 key。 */
    @Test
    fun `every fan entry has a name`() {
        SichuanWinSettlementIds.ALL_FAN_IDS.forEach { id -> assertTrue(SichuanFanTranslationKeys.keyForEntry(id) != null, "Missing fan name: $id") }
    }

    /** 沒有開啟換三張時，換牌方向停用並寫出原因；開啟時可以調整。 */
    @Test
    fun `the exchange direction follows the exchange three toggle`() {
        val presentation = sichuanGameConfigPresentation()
        val direction = presentation.field(SichuanGameConfigIds.EXCHANGE_DIRECTION)
        val disabled = checkNotNull(presentation.field(SichuanGameConfigIds.EXCHANGE_THREE).update)(GameConfig(SichuanRuleConfig()), GameConfigPresentationValue.BooleanValue(false))

        assertTrue(direction.isEnabled(GameConfig(SichuanRuleConfig())))
        assertFalse(direction.isEnabled(disabled))
        assertEquals(expected = false, actual = (disabled.ruleConfig as SichuanRuleConfig).exchangeThree)
        assertEquals(expected = SichuanGameConfigTranslationKeys.EXCHANGE_DIRECTION_DISABLED, actual = direction.disabledReasonTranslationKey)
    }

    /** 和牌後換牌只在血流成河時可以調整，其他時候停用並寫出原因。 */
    @Test
    fun `free discard after win follows blood flow`() {
        val presentation = sichuanGameConfigPresentation()
        val freeDiscard = presentation.field(SichuanGameConfigIds.FREE_DISCARD_AFTER_WIN)

        assertFalse(freeDiscard.isEnabled(GameConfig(SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_BATTLE))))
        assertTrue(freeDiscard.isEnabled(GameConfig(SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW))))
        assertEquals(expected = SichuanGameConfigTranslationKeys.FREE_DISCARD_AFTER_WIN_DISABLED, actual = freeDiscard.disabledReasonTranslationKey)
        val updated = checkNotNull(freeDiscard.update)(GameConfig(SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW)), GameConfigPresentationValue.BooleanValue(true))
        assertTrue((updated.ruleConfig as SichuanRuleConfig).freeDiscardAfterWin)
    }

    /** 最低和牌番數欄位讀寫規則設定的最低番數，可輸入 0 到 10 番，與封頂番數相同。 */
    @Test
    fun `the minimum fan field sets the minimum win constraint`() {
        val minimumFan = sichuanGameConfigPresentation().field(SichuanGameConfigIds.MINIMUM_FAN)

        val updated = checkNotNull(minimumFan.update)(GameConfig(SichuanRuleConfig()), GameConfigPresentationValue.IntegerValue(2))

        assertEquals(expected = 2, actual = (updated.ruleConfig as SichuanRuleConfig).minimumWinConstraint)
        assertEquals(expected = GameConfigPresentationValue.IntegerValue(2), actual = minimumFan.read(updated))
        assertEquals(expected = GameConfigPresentationValue.IntegerValue(0), actual = minimumFan.read(GameConfig(SichuanRuleConfig())))
        val editor = assertIs<GameConfigEditorSpec.IntegerInput>(minimumFan.editor)
        assertEquals(expected = 0..10, actual = editor.minimum..editor.maximum)
    }

    /** 最低番數不超過封頂番數：輸入超過封頂時以封頂為準，封頂調到最低番數以下時最低番數跟著降。 */
    @Test
    fun `the minimum fan stays within the fan cap`() {
        val presentation = sichuanGameConfigPresentation()
        val minimumFan = checkNotNull(presentation.field(SichuanGameConfigIds.MINIMUM_FAN).update)
        val fanCap = checkNotNull(presentation.field(SichuanGameConfigIds.FAN_CAP).update)
        fun GameConfig.sichuan() = ruleConfig as SichuanRuleConfig

        val capped = minimumFan(GameConfig(SichuanRuleConfig()), GameConfigPresentationValue.IntegerValue(5)).sichuan()
        assertEquals(expected = 3, actual = capped.minimumWinConstraint)

        val raised = fanCap(GameConfig(capped), GameConfigPresentationValue.IntegerValue(6)).sichuan()
        assertEquals(expected = 3 to 6, actual = raised.minimumWinConstraint to raised.scoreConfig.fanCap)

        val lowered = fanCap(GameConfig(capped), GameConfigPresentationValue.IntegerValue(1)).sichuan()
        assertEquals(expected = 1 to 1, actual = lowered.minimumWinConstraint to lowered.scoreConfig.fanCap)
    }

    /** 四川麻將不登記玩法，設定畫面顯示通用的「標準」。 */
    @Test
    fun `sichuan registers no variants`() {
        assertTrue(sichuanGameConfigPresentation().variants.isEmpty())
    }

    /** 流局結算依聽牌與否查大叫，所以一般流局登記聽牌與未聽的身分用語。 */
    @Test
    fun `normal exhaustive draw labels ready and not ready players`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(this) }

        assertEquals(
            expected = ExhaustiveDrawSettlementStatusLabels(
                beneficiaryTranslationKey = SichuanTranslationKeys.SETTLEMENT_READY,
                othersTranslationKey = SichuanTranslationKeys.SETTLEMENT_NOT_READY,
            ),
            actual = registry.findSettlementStatusLabels(SichuanExhaustiveDrawReason.Normal.id),
        )
    }

    private fun GameConfigPresentationDefinition.field(id: String) = fields.single { it.id == id }
}
