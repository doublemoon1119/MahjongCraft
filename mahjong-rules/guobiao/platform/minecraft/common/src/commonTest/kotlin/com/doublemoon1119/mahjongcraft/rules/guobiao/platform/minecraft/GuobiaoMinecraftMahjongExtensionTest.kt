package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameActionSoundPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 驗證國標麻將在 Minecraft 登記的文字、語音、結算番種與設定欄位。 */
class GuobiaoMinecraftMahjongExtensionTest {
    /** 聽牌提示的每個國標麻將狀態都有名稱。 */
    @Test
    fun `every readiness status has a name`() {
        val registry = DecisionStatusDisplayNameRegistryImpl().apply { GuobiaoMinecraftMahjongExtension.registerDecisionStatusDisplayNames(this) }

        listOf(
            GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY to GuobiaoTranslationKeys.HUD_WIN_TSUMO_ONLY,
            GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM to GuobiaoTranslationKeys.HUD_WIN_BELOW_MINIMUM,
        ).forEach { (statusId, key) -> assertEquals(expected = key, actual = registry.find(GuobiaoRuleModuleIds.GUOBIAO, statusId)) }
    }

    /** 每個宣告都有語音，開局自動補花與自己按下的補花使用同一段，音量比其他宣告小。 */
    @Test
    fun `every declaration has a voice`() {
        val definitions = mutableListOf<GameActionSoundDefinition>()
        GuobiaoMinecraftMahjongExtension.registerGameActionSounds(
            registry = object : GameActionSoundPresentationRegistrar {
                override val registrationKeys: Set<String> get() = emptySet()
                override val isFrozen: Boolean get() = false

                override fun register(definition: GameActionSoundDefinition) {
                    definitions += definition
                }
            },
        )

        val expected = mapOf(
            BuiltInGameActionSoundIds.CHI to GuobiaoGameActionVoiceSoundIds.CHI,
            BuiltInGameActionSoundIds.PON to GuobiaoGameActionVoiceSoundIds.PON,
            BuiltInGameActionSoundIds.KAN to GuobiaoGameActionVoiceSoundIds.KAN,
            BuiltInGameActionSoundIds.RON to GuobiaoGameActionVoiceSoundIds.HU,
            BuiltInGameActionSoundIds.TSUMO to GuobiaoGameActionVoiceSoundIds.TSUMO,
            GuobiaoGameAction.RevealFlower.id to GuobiaoGameActionVoiceSoundIds.FLOWER,
            BuiltInGameActionSoundIds.TILE_REPLACEMENT to GuobiaoGameActionVoiceSoundIds.FLOWER,
        )
        assertEquals(expected, definitions.associate { it.actionId to it.presentation.soundId })
        assertEquals(GuobiaoGameActionVoiceSoundIds.ALL.toSet(), definitions.map { it.presentation.soundId }.toSet())
        assertTrue(definitions.all { it.ruleModuleId == GuobiaoRuleModuleIds.GUOBIAO })
        assertEquals(
            expected = setOf(FLOWER_VOICE_VOLUME),
            actual = definitions.filter { it.presentation.soundId == GuobiaoGameActionVoiceSoundIds.FLOWER }.map { it.presentation.volume }.toSet(),
        )
    }

    /** 番種條目寫出番種名稱與番數，24 番以上的番種強調。 */
    @Test
    fun `fan entries show their name and fan`() {
        fun entry(type: GuobiaoFanType) = WinSettlementDetailEntry(GuobiaoWinSettlementIds.fan(type), WinSettlementQuantity(GuobiaoWinSettlementIds.FAN_UNIT, type.fan))
        fun shown(type: GuobiaoFanType, emphasis: EntryEmphasis) = PresentationValue.EntryListValue.Entry(
            translationKey = GuobiaoFanTranslationKeys.keyFor(type),
            trailingTranslationKey = GuobiaoTranslationKeys.SETTLEMENT_FAN_COUNT,
            trailingTranslationArgument = type.fan.toString(),
            emphasis = emphasis,
        )

        assertEquals(
            expected = listOf(shown(GuobiaoFanType.FullFlush, EntryEmphasis.HIGHLIGHTED), shown(GuobiaoFanType.PureStraight, EntryEmphasis.NORMAL)),
            actual = GuobiaoWinSettlementDetailTexts.fanText.entries(listOf(entry(GuobiaoFanType.FullFlush), entry(GuobiaoFanType.PureStraight))).entries,
        )
    }

    /** 每個番種都有自己的名稱。 */
    @Test
    fun `every fan has its own name`() {
        val keys = GuobiaoFanType.entries.map { GuobiaoFanTranslationKeys.keyForEntry(GuobiaoWinSettlementIds.fan(it)) }

        assertEquals(GuobiaoFanType.entries.size, keys.filterNotNull().distinct().size)
        assertEquals(GuobiaoFanTranslationKeys.ALL, keys.toSet())
    }

    /** 一般流局沿用共用名稱，無牌可補使用國標麻將自己的名稱。 */
    @Test
    fun `every draw reason has a display name`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { GuobiaoMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(this) }

        assertEquals(
            expected = mapOf(
                GuobiaoExhaustiveDrawReason.Normal.id to BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL,
                GuobiaoExhaustiveDrawReason.NoReplacementTile.id to GuobiaoTranslationKeys.EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
            ),
            actual = registry.reasonIds.associateWith { checkNotNull(registry.find(it)) },
        )
    }

    /** 八張花牌各有不同的牌名。 */
    @Test
    fun `every flower has its own display name`() {
        val registry = TileDisplayNameRegistryImpl().apply { GuobiaoMinecraftMahjongExtension.registerTileDisplayNames(this) }

        assertEquals(GuobiaoTileTypes.ALL.size, GuobiaoTileTypes.ALL.mapNotNull { registry.find(it) }.distinct().size)
    }

    /** 局數可選 1、4、8、16 局，預設 1 局。 */
    @Test
    fun `the game length offers four lengths`() {
        val field = field(GuobiaoGameConfigIds.GAME_LENGTH)
        val options = listOf(
            GuobiaoGameConfigIds.GAME_LENGTH_1,
            GuobiaoGameConfigIds.GAME_LENGTH_4,
            GuobiaoGameConfigIds.GAME_LENGTH_8,
            GuobiaoGameConfigIds.GAME_LENGTH_16,
        )

        assertEquals(options, assertIs<GameConfigEditorSpec.SingleChoice>(field.editor).optionIds)
        assertEquals(GameConfigPresentationValue.ChoiceValue(GuobiaoGameConfigIds.GAME_LENGTH_1), field.read(GameConfig(GuobiaoRuleConfig())))
        assertEquals(
            expected = listOf(1, 4, 8, 16),
            actual = options.map { option ->
                (checkNotNull(field.update)(GameConfig(GuobiaoRuleConfig()), GameConfigPresentationValue.ChoiceValue(option)).ruleConfig as GuobiaoRuleConfig).gameLength.totalRounds
            },
        )
    }

    /** 起和番數可輸入 1 到 8 番，預設 8 番。 */
    @Test
    fun `the minimum fan field sets the minimum win constraint`() {
        val field = field(GuobiaoGameConfigIds.MINIMUM_FAN)
        val updated = checkNotNull(field.update)(GameConfig(GuobiaoRuleConfig()), GameConfigPresentationValue.IntegerValue(3))

        assertEquals(GameConfigPresentationValue.IntegerValue(8), field.read(GameConfig(GuobiaoRuleConfig())))
        assertEquals(3, (updated.ruleConfig as GuobiaoRuleConfig).minimumWinConstraint)
        val editor = assertIs<GameConfigEditorSpec.IntegerInput>(field.editor)
        assertEquals(1..8, editor.minimum..editor.maximum)
    }

    /** 花牌預設使用，可以關閉。 */
    @Test
    fun `flower tiles can be turned off`() {
        val field = field(GuobiaoGameConfigIds.USE_FLOWER_TILES)
        val updated = checkNotNull(field.update)(GameConfig(GuobiaoRuleConfig()), GameConfigPresentationValue.BooleanValue(false))

        assertEquals(GameConfigPresentationValue.BooleanValue(true), field.read(GameConfig(GuobiaoRuleConfig())))
        assertEquals(false, (updated.ruleConfig as GuobiaoRuleConfig).useFlowerTiles)
    }

    /** 可以不補花預設關閉，可以開啟。 */
    @Test
    fun `optional flower replacement can be turned on`() {
        val field = field(GuobiaoGameConfigIds.OPTIONAL_FLOWER_REPLACEMENT)
        val updated = checkNotNull(field.update)(GameConfig(GuobiaoRuleConfig()), GameConfigPresentationValue.BooleanValue(true))

        assertEquals(GameConfigPresentationValue.BooleanValue(false), field.read(GameConfig(GuobiaoRuleConfig())))
        assertEquals(true, (updated.ruleConfig as GuobiaoRuleConfig).optionalFlowerReplacement)
    }

    /**
     * 取得設定欄位。
     *
     * @param id 欄位 ID。
     * @return 欄位定義。
     */
    private fun field(id: String) = guobiaoGameConfigPresentation().fields.single { it.id == id }
}
