package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.BuiltInGameConfigFields
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HongKongGameAction
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongTranslationKeys
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 驗證香港麻將在 Minecraft 登記的文字、語音、結算番種與設定欄位。 */
class HongKongMinecraftMahjongExtensionTest {
    /** 聽牌提示的每個香港麻將狀態都有名稱。 */
    @Test
    fun `every readiness status has a name`() {
        val registry = DecisionStatusDisplayNameRegistryImpl().apply { HongKongMinecraftMahjongExtension.registerDecisionStatusDisplayNames(this) }

        listOf(
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to HongKongTranslationKeys.HUD_WIN_TSUMO_ONLY,
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to HongKongTranslationKeys.HUD_WIN_BELOW_MINIMUM,
            HongKongDiscardReadinessAnalyzer.StatusIds.WIN_PASSED to HongKongTranslationKeys.HUD_WIN_PASSED,
            WaitingTileAvailabilityIds.WIN_AVAILABLE to HongKongTranslationKeys.HUD_WIN_AVAILABLE,
        ).forEach { (statusId, key) -> assertEquals(expected = key, actual = registry.find(HongKongRuleModuleIds.HONG_KONG, statusId)) }
    }

    /** 每個宣告都有語音，開局自動補花與自己按下的補花使用同一段，音量比其他宣告小。 */
    @Test
    fun `every declaration has a voice`() {
        val definitions = mutableListOf<GameActionSoundDefinition>()
        HongKongMinecraftMahjongExtension.registerGameActionSounds(
            registry = object : GameActionSoundPresentationRegistrar {
                override val registrationKeys: Set<String> get() = emptySet()
                override val isFrozen: Boolean get() = false

                override fun register(definition: GameActionSoundDefinition) {
                    definitions += definition
                }
            },
        )

        val expected = mapOf(
            BuiltInGameActionSoundIds.CHI to HongKongGameActionVoiceSoundIds.CHI,
            BuiltInGameActionSoundIds.PON to HongKongGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to HongKongGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to HongKongGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to HongKongGameActionVoiceSoundIds.TSUMO,
            HongKongGameAction.RevealFlower.id to HongKongGameActionVoiceSoundIds.FLOWER,
            BuiltInGameActionSoundIds.TILE_REPLACEMENT to HongKongGameActionVoiceSoundIds.FLOWER,
        )
        assertEquals(expected, definitions.associate { it.actionId to it.presentation.soundId })
        assertEquals(HongKongGameActionVoiceSoundIds.ALL.toSet(), definitions.map { it.presentation.soundId }.toSet())
        assertTrue(definitions.all { it.ruleModuleId == HongKongRuleModuleIds.HONG_KONG })
        assertEquals(
            expected = setOf(FLOWER_VOICE_VOLUME),
            actual = definitions.filter { it.presentation.soundId == HongKongGameActionVoiceSoundIds.FLOWER }.map { it.presentation.volume }.toSet(),
        )
    }

    /** 番種條目寫出番種名稱與番數，例牌強調。 */
    @Test
    fun `fan entries show their name and fan`() {
        fun entry(type: HongKongFanType) = WinSettlementDetailEntry(HongKongWinSettlementIds.fan(type), WinSettlementQuantity(HongKongWinSettlementIds.FAN_UNIT, type.fan))
        fun shown(type: HongKongFanType, emphasis: EntryEmphasis) = PresentationValue.EntryListValue.Entry(
            translationKey = HongKongFanTranslationKeys.keyFor(type),
            trailingTranslationKey = HongKongTranslationKeys.SETTLEMENT_FAN_COUNT,
            trailingTranslationArgument = type.fan.toString(),
            emphasis = emphasis,
        )

        assertEquals(
            expected = listOf(shown(HongKongFanType.NineGates, EntryEmphasis.HIGHLIGHTED), shown(HongKongFanType.FullFlush, EntryEmphasis.NORMAL)),
            actual = HongKongWinSettlementDetailTexts.fanText.entries(listOf(entry(HongKongFanType.NineGates), entry(HongKongFanType.FullFlush))).entries,
        )
    }

    /** 每個番種都有自己的名稱。 */
    @Test
    fun `every fan has its own name`() {
        val keys = HongKongFanType.entries.map { HongKongFanTranslationKeys.keyForEntry(HongKongWinSettlementIds.fan(it)) }

        assertEquals(HongKongFanType.entries.size, keys.filterNotNull().distinct().size)
        assertEquals(HongKongFanTranslationKeys.ALL, keys.toSet())
    }

    /** 一般流局沿用共用名稱，無牌可補使用香港麻將自己的名稱。 */
    @Test
    fun `every draw reason has a display name`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { HongKongMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(this) }

        assertEquals(
            expected = mapOf(
                HongKongExhaustiveDrawReason.Normal.id to BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL,
                HongKongExhaustiveDrawReason.NoReplacementTile.id to HongKongTranslationKeys.EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
            ),
            actual = registry.reasonIds.associateWith { checkNotNull(registry.find(it)) },
        )
    }

    /** 八張花牌各有不同的牌名。 */
    @Test
    fun `every flower has its own display name`() {
        val registry = TileDisplayNameRegistryImpl().apply { HongKongMinecraftMahjongExtension.registerTileDisplayNames(this) }

        assertEquals(HongKongTileTypes.ALL.size, HongKongTileTypes.ALL.mapNotNull { registry.find(it) }.distinct().size)
    }

    /** 局數可選 1、4、8、16 局，預設 1 局。 */
    @Test
    fun `the game length offers four lengths`() {
        val field = field(HongKongGameConfigIds.GAME_LENGTH)
        val options = listOf(
            HongKongGameConfigIds.GAME_LENGTH_1,
            HongKongGameConfigIds.GAME_LENGTH_4,
            HongKongGameConfigIds.GAME_LENGTH_8,
            HongKongGameConfigIds.GAME_LENGTH_16,
        )

        assertEquals(options, assertIs<GameConfigEditorSpec.SingleChoice>(field.editor).optionIds)
        assertEquals(GameConfigPresentationValue.ChoiceValue(HongKongGameConfigIds.GAME_LENGTH_1), field.read(GameConfig(HongKongRuleConfig())))
        assertEquals(
            expected = listOf(1, 4, 8, 16),
            actual = options.map { option ->
                (checkNotNull(field.update)(GameConfig(HongKongRuleConfig()), GameConfigPresentationValue.ChoiceValue(option)).ruleConfig as HongKongRuleConfig).gameLength.totalRounds
            },
        )
    }

    /** 起糊番數可輸入 1 到 3 番，預設 3 番。 */
    @Test
    fun `the minimum fan field sets the minimum win constraint`() {
        val field = field(HongKongGameConfigIds.MINIMUM_FAN)
        val updated = checkNotNull(field.update)(GameConfig(HongKongRuleConfig()), GameConfigPresentationValue.IntegerValue(2))

        assertEquals(GameConfigPresentationValue.IntegerValue(3), field.read(GameConfig(HongKongRuleConfig())))
        assertEquals(2, (updated.ruleConfig as HongKongRuleConfig).minimumWinConstraint)
        val editor = assertIs<GameConfigEditorSpec.IntegerInput>(field.editor)
        assertEquals(1..3, editor.minimum..editor.maximum)
    }

    /** 花牌與包牌預設開啟，多人食糊與連莊預設關閉，各自只改變自己的設定。 */
    @Test
    fun `every switch changes its own setting`() {
        val expected = mapOf(
            HongKongGameConfigIds.USE_FLOWER_TILES to HongKongRuleConfig(useFlowerTiles = false),
            HongKongGameConfigIds.LIABILITY to HongKongRuleConfig(liability = false),
            HongKongGameConfigIds.MULTIPLE_WINNERS to HongKongRuleConfig(multipleWinners = true),
            HongKongGameConfigIds.DEALER_REPEATS to HongKongRuleConfig(dealerRepeats = true),
        )

        expected.forEach { (id, config) ->
            val field = field(id)
            val initial = assertIs<GameConfigPresentationValue.BooleanValue>(field.read(GameConfig(HongKongRuleConfig())))
            val updated = checkNotNull(field.update)(GameConfig(HongKongRuleConfig()), GameConfigPresentationValue.BooleanValue(!initial.enabled))
            assertEquals(config, updated.ruleConfig, id)
        }
    }

    /** 分數分類有出銃付法與番數倍率，各自只改變自己的設定。 */
    @Test
    fun `the score settings can be changed`() {
        val expected = mapOf(
            HongKongGameConfigIds.DISCARD_PAYMENT_DISCARDER_ONLY to HongKongScoreConfig(),
            HongKongGameConfigIds.DISCARD_PAYMENT_SHARED to HongKongScoreConfig(discardPayment = HongKongDiscardPayment.Shared),
            HongKongGameConfigIds.POINT_SCALE_HALF_SPICY to HongKongScoreConfig(),
            HongKongGameConfigIds.POINT_SCALE_FULL_SPICY to HongKongScoreConfig(pointScale = HongKongPointScale.FullSpicy),
        )
        val fields = hongKongGameConfigPresentation().fields.filter { it.categoryId == BuiltInGameConfigFields.SCORE }
        val changed = fields.flatMap { field ->
            assertIs<GameConfigEditorSpec.SingleChoice>(field.editor).optionIds.map { option ->
                val value = GameConfigPresentationValue.ChoiceValue(option)
                val updated = checkNotNull(field.update)(GameConfig(HongKongRuleConfig()), value)
                assertEquals(value, field.read(updated))
                option to (updated.ruleConfig as HongKongRuleConfig).scoreConfig
            }
        }

        assertEquals(listOf(HongKongGameConfigIds.DISCARD_PAYMENT, HongKongGameConfigIds.POINT_SCALE), fields.map { it.id })
        assertEquals(expected, changed.toMap())
    }

    /** 連莊次數只在連莊時顯示，排在圈風與局數之後。桌面局況面板的圈風與局數分成兩行。 */
    @Test
    fun `the dealer streak shows only while the dealer repeats`() {
        fun table(comboCount: Int) = FakeTableStateFactory.create(config = HongKongRuleConfig()).copy(comboCount = comboCount)
        fun lines(comboCount: Int) = HongKongRoundInfoLines.buildLines(table(comboCount)).map { it.key }
        fun tableLines(comboCount: Int) = HongKongRoundInfoLines.buildTableLines(table(comboCount)).map { it.key }

        assertEquals(listOf(HONG_KONG_ROUND_TITLE_LINE, BuiltInRoundInfoLineKeys.WALL_REMAINING), lines(comboCount = 0))
        assertEquals(listOf(HONG_KONG_ROUND_TITLE_LINE, HONG_KONG_DEALER_STREAK_LINE, BuiltInRoundInfoLineKeys.WALL_REMAINING), lines(comboCount = 2))
        assertEquals(listOf(HONG_KONG_TABLE_WIND_LINE, HONG_KONG_TABLE_HAND_LINE, BuiltInRoundInfoLineKeys.WALL_REMAINING), tableLines(comboCount = 0))
        assertEquals(
            expected = listOf(HONG_KONG_TABLE_WIND_LINE, HONG_KONG_TABLE_HAND_LINE, HONG_KONG_DEALER_STREAK_LINE, BuiltInRoundInfoLineKeys.WALL_REMAINING),
            actual = tableLines(comboCount = 2),
        )
    }

    /**
     * 取得設定欄位。
     *
     * @param id 欄位 ID。
     * @return 欄位定義。
     */
    private fun field(id: String) = hongKongGameConfigPresentation().fields.single { it.id == id }
}
